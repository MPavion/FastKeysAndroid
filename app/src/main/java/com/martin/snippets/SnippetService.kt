package com.martin.snippets

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import kotlin.math.hypot
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SnippetService : AccessibilityService() {

    private lateinit var wm: WindowManager

    // corner swipe trigger + picker panel
    private var trigger: View? = null
    private var triggerCorner = -1
    private var edgeTab: View? = null
    private var edgeKey = -1
    private var fullPanel: View? = null
    private var fullPkg = ""
    private var panel: View? = null
    private var fillPanel: View? = null
    private var pinView: View? = null

    // typed-trigger suggestion bar
    private var bar: View? = null
    private var barStart = -1
    private var barCursor = -1
    private var barTrig = ""
    private var ignoreUntil = 0L

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** Set while the service is running, so the text-selection menu entry can open the picker. */
        @Volatile var instance: SnippetService? = null
    }

    fun showPicker() = openFull()

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        Store.load(this)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        hidePanel(); hideFull(); hideFill(); hideTrigger(); hideBar()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        event.packageName?.toString()?.let { p ->
            if (p != Store.appPkg && p != packageName && p != "com.android.systemui" && p != imePkg()) Store.appPkg = p
        }
        if (fullPanel != null || fillPanel != null) {
            // close our full-screen overlays if the user leaves for another app (Home, app switch)
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val p = event.packageName?.toString()
                if (p != null && p != packageName && p != fullPkg && p != imePkg()) { hideFull(); hideFill() }
            }
            return
        }
        if (Store.isSkipped(this, Store.appPkg)) {   // a skipped app: show nothing, read nothing
            hideTrigger(); hidePanel(); hideBar()
            return
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> { onTyped(event); return }
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                if (bar != null) {
                    val n = event.source
                    if (n == null || n.textSelectionEnd != barCursor) hideBar()
                }
                return
            }
        }
        if (focusedEditable() != null) showTrigger() else { hideTrigger(); hidePanel(); hideBar() }
    }

    private fun focusedEditable(): AccessibilityNodeInfo? {
        val n = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        return if (n.isEditable && !n.isPassword) n else null
    }

    private fun cornerGravity(corner: Int) = when (corner) {
        0 -> Gravity.TOP or Gravity.LEFT
        1 -> Gravity.TOP or Gravity.RIGHT
        2 -> Gravity.BOTTOM or Gravity.LEFT
        else -> Gravity.BOTTOM or Gravity.RIGHT
    }

    // ===== PIN lock for sensitive snippets ===================================================

    private fun needsPin(s: Snippet) = Store.isLocked(s) && !Store.isUnlocked()

    private fun shownText(s: Snippet) =
        if (needsPin(s)) "\uD83D\uDD12 Locked \u2013 PIN needed" else s.text.replace("\n", " ")

    private fun hidePin() {
        pinView?.let {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            runCatching { wm.removeView(it) }
        }
        pinView = null
    }

    private fun insertAfterPin(node: AccessibilityNodeInfo, s: Snippet) {
        val ss = node.textSelectionStart
        val se = node.textSelectionEnd
        fullPkg = node.packageName?.toString() ?: ""
        askPin {
            if (placeholders(s.text).isEmpty()) restoreAndInsert(node, s.text, ss, se)
            else askFields(s.text) { restoreAndInsert(node, it, ss, se) }
        }
    }

    /** One PIN entry unlocks every locked snippet for 15 minutes; then [onOk] runs. */
    @SuppressLint("ClickableViewAccessibility")
    private fun askPin(onOk: () -> Unit) {
        if (Store.isUnlocked()) { onOk(); return }
        hidePin()
        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (e.action == KeyEvent.ACTION_UP) hidePin()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(16).toFloat() }
        root.setPadding(px(20), px(18), px(20), px(14))
        root.addView(TextView(this).apply {
            text = "Enter PIN"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK)
        })
        val msg = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.GRAY)
            text = if (Store.hasPin(this@SnippetService)) "Unlocks locked snippets for 15 minutes."
            else "No PIN set yet. Open the app and set one under Locked snippets."
            setPadding(0, px(4), 0, px(8))
        }
        root.addView(msg)
        val et = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            isEnabled = Store.hasPin(this@SnippetService)
        }
        root.addView(et)
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if ((s?.length ?: 0) < 4) return
                val wait = Store.lockoutSeconds()
                if (wait > 0) { msg.text = "Too many tries. Wait $wait s."; et.setText(""); return }
                if (Store.checkPin(this@SnippetService, s.toString())) {
                    hidePin()
                    onOk()
                } else {
                    msg.text = if (Store.lockoutSeconds() > 0) "Too many tries. Wait 30 s." else "Wrong PIN."
                    msg.setTextColor(Color.rgb(180, 0, 0))
                    et.setText("")
                }
            }
        })
        root.addView(TextView(this).apply {
            text = "Cancel"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
            setPadding(0, px(14), 0, px(4))
            setOnClickListener { hidePin() }
        })
        val dm = resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            (dm.widthPixels * 0.82).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.5f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        }
        runCatching { wm.addView(root, lp) }.onSuccess {
            pinView = root
            et.post {
                et.requestFocus()
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    // ===== typed triggers: suggestions, number picks, auto-expand ===========================

    private fun onTyped(e: AccessibilityEvent) {
        if (!Store.typing(this) || e.packageName == packageName) return
        if (System.currentTimeMillis() < ignoreUntil) return
        val node = e.source ?: return
        if (!node.isEditable || node.isPassword || node.isShowingHintText) { hideBar(); return }
        val text = node.text?.toString() ?: run { hideBar(); return }
        var cur = node.textSelectionEnd
        if (cur < 0 || cur > text.length) cur = text.length
        val before = text.substring(0, cur)
        if (before.isEmpty()) { hideBar(); return }
        val last = before.last()

        // 1. a digit right after a multi-variant trigger picks that variant ("zmob3")
        if (last in '1'..'9') {
            val m = Store.matchAtEnd(this, before.dropLast(1))
            if (m != null && m.second.size >= 2) {
                val i = last - '1'
                if (i < m.second.size) {
                    expandTyped(node, text, m.first, cur, m.second[i].text, "", m.second[i])
                    hideBar()
                    return
                }
            }
        }

        // 2. a space or punctuation after a single-variant trigger expands it
        if (Store.autoExpand(this) && (last.isWhitespace() || last in ".,;:!?")) {
            val m = Store.matchAtEnd(this, before.dropLast(1))
            if (m != null && m.second.size == 1 && m.second[0].auto) {
                expandTyped(node, text, m.first, cur, m.second[0].text, last.toString(), m.second[0])
                hideBar()
                return
            }
        }

        // 3. otherwise show the permutations for a trigger being typed
        val m = Store.matchAtEnd(this, before)
        if (m != null && m.second.size >= 2) {   // numbered choices only for shared triggers
            showBar(node, m.first, cur, before.substring(m.first), m.second)
        } else if (!showKeywords(node, before, cur) && !showWords(node, before, cur)) {
            hideBar()
        }
    }

    /** Short key prefix (e.g. zz): while a word starting with it is typed, offer the triggers that match so far. */
    private fun showKeywords(node: AccessibilityNodeInfo, before: String, cur: Int): Boolean {
        val keys = Store.keyPrefixes(this)
        if (keys.isEmpty()) return false
        var ws = before.length
        while (ws > 0 && (before[ws - 1].isLetterOrDigit() || before[ws - 1] == '-' || before[ws - 1] == '_')) ws--
        val word = before.substring(ws)
        if (word.length < 2 || keys.none { word.lowercase().startsWith(it) }) return false
        val found = Store.prefixMatches(this, word)
        if (found.isEmpty()) return false
        showBar(node, ws, cur, word, found, prefix = true)
        return true
    }

    // ===== word suggestions =================================================================

    private fun showWords(node: AccessibilityNodeInfo, before: String, cur: Int): Boolean {
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        val partial = before.substring(i)
        if (partial.length < 3) return false
        val words = Store.suggest(this, partial).map {
            if (partial[0].isUpperCase()) it.replaceFirstChar { c -> c.uppercase() } else it
        }
        if (words.isEmpty()) return false
        if (bar != null && barTrig == partial && barStart == i) return true
        hideBar()
        barCursor = cur; barStart = i; barTrig = partial
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(px(6), px(4), px(6), px(4))
            background = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = px(12).toFloat(); setStroke(px(1), Color.LTGRAY)
            }
            elevation = px(8).toFloat()
        }
        words.forEach { w ->
            root.addView(TextView(this).apply {
                text = w
                textSize = 16f
                setTextColor(Color.BLACK)
                setPadding(px(14), px(8), px(14), px(8))
                setOnClickListener {
                    node.refresh()
                    val t = node.text?.toString()
                    if (t != null) {
                        var c2 = node.textSelectionEnd
                        if (c2 < 0 || c2 > t.length) c2 = t.length
                        if (c2 - i == partial.length && t.regionMatches(i, partial, 0, partial.length, ignoreCase = true))
                            replace(node, t, i, c2, w, " ")
                    }
                    hideBar()
                }
            })
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            val top = imeTop()
            y = (if (top != null) (dm.heightPixels - top).coerceAtLeast(0) else px(24)) + px(6)
        }
        runCatching { wm.addView(root, lp) }.onSuccess { bar = root }
        return true
    }

    private fun replace(
        node: AccessibilityNodeInfo, text: String, start: Int, end: Int,
        repl: String, suffix: String
    ) {
        val (r, cp) = Tokens.resolve(this, repl)
        val out = text.substring(0, start) + r + suffix + text.substring(end)
        val pos = if (cp >= 0) start + cp else start + r.length + suffix.length
        ignoreUntil = System.currentTimeMillis() + 400   // ignore the echo of our own edit
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val sel = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        }
    }

    private fun imeTop(): Int? = runCatching {
        windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let {
            val r = Rect(); it.getBoundsInScreen(r); r.top
        }
    }.getOrNull()

    private fun showBar(
        node: AccessibilityNodeInfo, start: Int, cur: Int, trig: String, list: List<Snippet>,
        prefix: Boolean = false
    ) {
        barCursor = cur
        if (bar != null && barTrig == trig && barStart == start) return
        hideBar()
        barStart = start
        barTrig = trig

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(8), px(6), px(8), px(6))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = px(12).toFloat()
                setStroke(px(1), Color.LTGRAY)
            }
            elevation = px(8).toFloat()
        }
        val hint = if (prefix) "tap to insert" else if (list.size <= 9) "type 1-${list.size} or tap" else "type 1-9 or tap"
        root.addView(TextView(this).apply {
            text = "$trig  ·  $hint"
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(px(4), 0, 0, px(4))
        })

        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.forEachIndexed { i, s ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(4), px(6), px(4), px(6))
                setOnClickListener { pick(node, s) }
            }
            if (prefix) {
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col.addView(pill(s.trigger, uiPrimary, Color.rgb(232, 235, 250)),
                    LinearLayout.LayoutParams(-2, -2))
                col.addView(TextView(this).apply {
                    text = shownText(s).replace("\n", " ")
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    textSize = 14f
                    setTextColor(uiSub)
                })
                row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                row.addView(TextView(this).apply {
                    text = if (i < 9) "${i + 1}" else "•"
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(60, 90, 160))
                        cornerRadius = px(12).toFloat()
                    }
                }, LinearLayout.LayoutParams(px(24), px(24)).apply { rightMargin = px(10) })
                row.addView(TextView(this).apply {
                    text = shownText(s)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    textSize = 15f
                    setTextColor(Color.BLACK)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            rows.addView(row)
        }
        val scroll = ScrollView(this).apply { addView(rows) }
        root.addView(scroll)

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val shown = minOf(list.size, 6)
        val lp = WindowManager.LayoutParams(
            (dm.widthPixels * 0.94).toInt(),
            px(30) + shown * px(if (prefix) 56 else 38) + px(12),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            val top = imeTop()
            y = (if (top != null) (dm.heightPixels - top).coerceAtLeast(0) else px(24)) + px(6)
        }
        runCatching { wm.addView(root, lp) }.onSuccess { bar = root }
    }

    private fun hideBar() {
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        barStart = -1
        barTrig = ""
    }

    private fun pick(node: AccessibilityNodeInfo, s: Snippet) {
        node.refresh()
        val text = node.text?.toString() ?: return
        var cur = node.textSelectionEnd
        if (cur < 0 || cur > text.length) cur = text.length
        val ok = barStart >= 0 && cur - barStart == barTrig.length &&
            text.regionMatches(barStart, barTrig, 0, barTrig.length, ignoreCase = true)
        if (ok) expandTyped(node, text, barStart, cur, s.text, "", s)
        hideBar()
    }

    // ===== corner swipe trigger =============================================================

    private fun realMetrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm
    }

    private val ui by lazy { Handler(mainLooper) }

    /** Corner square: swipe inward to open; touch and hold, then drag, to move it to another corner. */
    @SuppressLint("ClickableViewAccessibility")
    private fun showCornerView() {
        val corner = Store.corner(this)
        if (trigger != null && triggerCorner == corner) return
        hideCornerView()

        val size = px(48)
        val v = View(this)
        v.background = GradientDrawable().apply {
            setColor(Color.argb(50, 120, 120, 120))
            cornerRadius = px(10).toFloat()
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = cornerGravity(corner) }

        var sx = 0f
        var sy = 0f
        var fired = false
        var dragging = false
        val longPress = Runnable {
            dragging = true
            fired = true
            Haptics.pickup(this)
            v.alpha = 0.9f
            lp.gravity = Gravity.TOP or Gravity.LEFT
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            runCatching { wm.updateViewLayout(v, lp) }
        }
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = ev.rawX; sy = ev.rawY; fired = false; dragging = false
                    ui.postDelayed(longPress, 450)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        lp.x = (ev.rawX - size / 2).toInt()
                        lp.y = (ev.rawY - size / 2).toInt()
                        runCatching { wm.updateViewLayout(v, lp) }
                    } else if (!fired) {
                        val dx = ev.rawX - sx
                        val dy = ev.rawY - sy
                        if (hypot(dx, dy) > px(10)) ui.removeCallbacks(longPress)
                        val right = corner == 1 || corner == 3
                        val bottom = corner >= 2
                        val inX = if (right) -dx else dx
                        val inY = if (bottom) -dy else dy
                        if (inX + inY > px(56)) { fired = true; openFromCorner() }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(longPress)
                    if (dragging) {
                        dragging = false
                        Haptics.drop(this)
                        val dm = realMetrics()
                        val r = ev.rawX > dm.widthPixels / 2f
                        val b = ev.rawY > dm.heightPixels / 2f
                        Store.setCorner(this, (if (b) 2 else 0) + (if (r) 1 else 0))
                        ui.post { hideCornerView(); showCornerView() }
                    }
                }
            }
            true
        }

        runCatching { wm.addView(v, lp) }.onSuccess {
            trigger = v
            triggerCorner = corner
        }
    }

    private fun hideCornerView() {
        trigger?.let { runCatching { wm.removeView(it) } }
        trigger = null
        triggerCorner = -1
    }

    private fun showTrigger() {
        val mode = Store.triggerMode(this)
        if (mode == 1) hideCornerView() else showCornerView()
        if (mode == 0) hideEdgeTab() else showEdgeTab()
    }

    private fun hideTrigger() { hideCornerView(); hideEdgeTab() }

    private fun openFromCorner() { if (Store.cornerFull(this)) openFull() else openPanel() }

    // ===== edge tab: swipe inward from the screen edge to open full-screen search ===========

    /** Edge tab: swipe inward to open search; touch and hold, then drag, to move it (snaps to the nearest edge). */
    @SuppressLint("ClickableViewAccessibility")
    private fun showEdgeTab() {
        val side = Store.edgeSide(this)
        val key = side * 10 + Store.edgeSize(this)
        if (edgeTab != null && edgeKey == key) return
        hideEdgeTab()
        val right = side == 1
        val scale = when (Store.edgeSize(this)) { 0 -> 0.7f; 2 -> 1.4f; else -> 1f }   // medium = the original size
        val w = px((36 * scale).toInt())
        val h = px((110 * scale).toInt())
        val dm = realMetrics()
        val y0 = Store.edgeY(this).let { if (it < 0) (dm.heightPixels * 0.35f).toInt() else it }
            .coerceIn(0, maxOf(0, dm.heightPixels - h))
        val v = TextView(this).apply {
            text = if (right) "\u2039" else "\u203a"   // single angle quote pointing inward
            textSize = 22f * scale
            gravity = Gravity.CENTER
            setTextColor(Color.argb(160, 90, 90, 90))
            background = GradientDrawable().apply {
                setColor(Color.argb(60, 120, 120, 120))
                val r = px(12).toFloat()
                cornerRadii = if (right) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            }
        }
        val lp = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = if (right) dm.widthPixels - w else 0
            y = y0
        }

        var sx = 0f
        var sy = 0f
        var fired = false
        var dragging = false
        val longPress = Runnable {
            dragging = true
            fired = true
            Haptics.pickup(this)
            v.alpha = 0.9f
        }
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = ev.rawX; sy = ev.rawY; fired = false; dragging = false
                    ui.postDelayed(longPress, 450)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        lp.x = (ev.rawX - w / 2).toInt().coerceIn(0, dm.widthPixels - w)
                        lp.y = (ev.rawY - h / 2).toInt().coerceIn(0, dm.heightPixels - h)
                        runCatching { wm.updateViewLayout(v, lp) }
                    } else if (!fired) {
                        if (hypot(ev.rawX - sx, ev.rawY - sy) > px(10)) ui.removeCallbacks(longPress)
                        val inward = if (right) sx - ev.rawX else ev.rawX - sx
                        if (inward > px(40)) { fired = true; openFull() }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(longPress)
                    if (dragging) {
                        dragging = false
                        Haptics.drop(this)
                        Store.setEdgeSide(this, if (ev.rawX < dm.widthPixels / 2f) 0 else 1)
                        Store.setEdgeY(this, lp.y)
                        ui.post { hideEdgeTab(); showEdgeTab() }
                    }
                }
            }
            true
        }
        runCatching { wm.addView(v, lp) }.onSuccess {
            edgeTab = v
            edgeKey = key
            // keep Android's back-swipe gesture from stealing touches on the tab (API 29+)
            if (Build.VERSION.SDK_INT >= 29) v.post {
                runCatching { v.systemGestureExclusionRects = listOf(Rect(0, 0, w, h)) }
            }
        }
    }

    private fun hideEdgeTab() {
        edgeTab?.let { runCatching { wm.removeView(it) } }
        edgeTab = null
        edgeKey = -1
    }

    // ===== full-screen search ===============================================================

    private fun imePkg(): String =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/') ?: ""

    /** First sentence of the snippet (first line, up to the first . ! ?), capped; searched instead of the whole body. */
    private fun lead(s: Snippet): String {
        if (needsPin(s)) return ""   // locked text is not searchable
        val line = s.text.trimStart().lineSequence().firstOrNull() ?: ""
        val end = line.indexOfFirst { it == '.' || it == '!' || it == '?' }
        return (if (end >= 0) line.substring(0, end + 1) else line).take(100)
    }

    private fun matches(q: String): List<Snippet> {
        val toks = q.lowercase().split(' ', '\n').filter { it.isNotEmpty() }
        if (toks.isEmpty()) return Store.ranked(this, Store.active())
        val first = toks[0]
        fun score(s: Snippet): Int {
            val t = s.trigger.lowercase()
            val a = s.abbr.lowercase()
            return when {
                t == first -> 0
                t.startsWith(first) -> 1
                a.startsWith(first) -> 2
                a.contains(first) -> 3
                t.contains(first) -> 4
                else -> 5
            }
        }
        return Store.active()
            .filter { s ->
                val hay = (s.trigger + " " + s.abbr + " " + lead(s)).lowercase()
                toks.all { hay.contains(it) }
            }
            .sortedWith(compareBy<Snippet> { score(it) }
                .thenByDescending { Store.isPinned(this, it) }.thenByDescending { Store.useCount(this, it) })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openFull() {
        val node = focusedEditable() ?: return
        hidePanel(); hideBar(); hideFull()
        Store.load(this)
        val selStart = node.textSelectionStart
        val selEnd = node.textSelectionEnd
        fullPkg = node.packageName?.toString() ?: ""

        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (e.action == KeyEvent.ACTION_UP) hideFull()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(uiBg)

        val et = EditText(this).apply {
            hint = "Type to search snippets"
            setSingleLine()
            textSize = 17f
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(uiInk)
            setHintTextColor(uiSub)
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(12).toFloat() }
            setPadding(px(14), px(12), px(14), px(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(uiPrimary)
            setPadding(px(12), px(40), px(8), px(14))
        }
        header.addView(et, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val selTxtFull = selectionOf(node, selStart, selEnd)
        header.addView(TextView(this).apply {
            text = "\uFF0B"   // save the selected text as a new snippet
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(px(16), px(8), px(8), px(8))
            setOnClickListener { saveSelection(selTxtFull) }
        })
        header.addView(TextView(this).apply {
            text = "\u2699"   // gear: open the app's settings
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(px(16), px(8), px(8), px(8))
            setOnClickListener { openSettings() }
        })
        header.addView(TextView(this).apply {
            text = "\u2715"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(px(16), px(8), px(8), px(8))
            setOnClickListener { hideFull() }
        })
        root.addView(header)

        var selected: String? = null
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(px(12), px(4), px(12), px(0))
            clipToPadding = false
            addView(chips)
        })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(12), px(6), px(12), px(12))
        }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        lateinit var fill: () -> Unit
        lateinit var buildChips: () -> Unit
        buildChips = { groupChips(chips, selected) { selected = it; buildChips(); fill() } }
        buildChips()

        fill = {
            list.removeAllViews()
            val shown = matches(et.text.toString())
                .filter { inGroup(it.group, selected) }
                .take(80)
            if (shown.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "No matching snippets."
                    setTextColor(uiSub)
                    setPadding(px(4), px(16), px(4), px(16))
                })
            }
            shown.forEach { s ->
                list.addView(
                    snippetCard(s, 2, true,
                        onLong = { Store.togglePin(this@SnippetService, s); fill() }) {
                        if (needsPin(s)) askPin { pickFull(node, s, selStart, selEnd) }
                        else pickFull(node, s, selStart, selEnd)
                    },
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(8) }
                )
            }
        }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { fill() }
            override fun afterTextChanged(s: Editable?) {}
        })
        fill()

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,   // focusable: takes the keyboard
            PixelFormat.OPAQUE
        ).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        }
        runCatching { wm.addView(root, lp) }.onSuccess {
            fullPanel = root
            Haptics.tick(this)
            et.post {
                et.requestFocus()
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun hideFull() {
        fullPanel?.let {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            runCatching { wm.removeView(it) }
        }
        fullPanel = null
    }

    /** Close the search, hand focus back to the original field, then insert at the old cursor. */
    private fun pickFull(node: AccessibilityNodeInfo, s: Snippet, selStart: Int, selEnd: Int) {
        hideFull()
        Store.bump(this, s)
        fullPkg = node.packageName?.toString() ?: fullPkg
        if (placeholders(s.text).isEmpty()) restoreAndInsert(node, s.text, selStart, selEnd)
        else askFields(s.text) { restoreAndInsert(node, it, selStart, selEnd) }
    }

    // ===== fill-in fields: [NAME] style placeholders =========================================

    private val ph = Regex("\\[([A-Za-z][^\\[\\]\\n]{0,59})\\](?!\\()")

    private fun placeholders(t: String): List<String> =
        ph.findAll(t).map { it.groupValues[1] }.distinctBy { it.lowercase() }.toList()

    private fun merge(t: String, vals: Map<String, String>): String =
        ph.replace(t) { m ->
            vals[m.groupValues[1].lowercase()]?.takeIf { it.isNotEmpty() } ?: m.value
        }

    /** Hand focus back to the original field, then insert at the saved cursor. */
    private fun restoreAndInsert(node: AccessibilityNodeInfo, text: String, ss: Int, se: Int) {
        ui.postDelayed({
            node.refresh()
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            insert(node, text, ss, se)
        }, 300)
    }

    private fun insertWithFields(node: AccessibilityNodeInfo, text: String) {
        if (placeholders(text).isEmpty()) { insert(node, text); return }
        val ss = node.textSelectionStart
        val se = node.textSelectionEnd
        fullPkg = node.packageName?.toString() ?: ""
        askFields(text) { restoreAndInsert(node, it, ss, se) }
    }

    /** Typed trigger: ask for the fields first, then swap the trigger text for the merged snippet. */
    private fun expandTyped(
        node: AccessibilityNodeInfo, text: String, start: Int, end: Int, repl: String, suffix: String,
        gate: Snippet? = null
    ) {
        gate?.let { Store.bump(this, it) }
        if (gate != null && needsPin(gate)) {
            val trig = text.substring(start, end)
            hideBar()
            askPin {
                ui.postDelayed({
                    node.refresh()
                    node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    val cur = node.text?.toString() ?: ""
                    if (start + trig.length <= cur.length && cur.regionMatches(start, trig, 0, trig.length)) {
                        expandTyped(node, cur, start, start + trig.length, repl, suffix)
                    } else insertWithFields(node, repl)
                }, 300)
            }
            return
        }
        if (placeholders(repl).isEmpty()) { replace(node, text, start, end, repl, suffix); return }
        val orig = text.substring(start, end)
        fullPkg = node.packageName?.toString() ?: ""
        askFields(repl) { merged ->
            ui.postDelayed({
                node.refresh()
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val cur = node.text?.toString() ?: ""
                if (start + orig.length <= cur.length && cur.regionMatches(start, orig, 0, orig.length)) {
                    replace(node, cur, start, start + orig.length, merged, suffix)
                } else insert(node, merged)
            }, 300)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun askFields(snippet: String, onReady: (String) -> Unit) {
        val names = placeholders(snippet)
        if (names.isEmpty()) { onReady(snippet); return }
        hideFill(); hideBar(); hidePanel()

        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (e.action == KeyEvent.ACTION_UP) hideFill()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)
        root.setPadding(px(16), px(40), px(16), px(8))

        root.addView(TextView(this).apply {
            text = "Fill in"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = snippet.replace("\n", " ").take(90)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, px(8))
        })

        val fields = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val inputs = LinkedHashMap<String, EditText>()
        lateinit var done: () -> Unit
        names.forEachIndexed { i, n ->
            fields.addView(TextView(this).apply {
                text = n
                textSize = 13f
                setTextColor(Color.GRAY)
                setPadding(px(4), px(12), 0, 0)
            })
            val last = i == names.size - 1
            val et = EditText(this).apply {
                textSize = 17f
                setTextColor(Color.BLACK)
                if (n.length > 20) {
                    minLines = 3
                    gravity = Gravity.TOP
                } else {
                    setSingleLine()
                    imeOptions = if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
                    setOnEditorActionListener { _, a, _ ->
                        if (a == EditorInfo.IME_ACTION_DONE) { done(); true } else false
                    }
                }
            }
            inputs[n.lowercase()] = et
            fields.addView(et)
            val kind = pickerKind(n)
            if (kind != 0) fields.addView(pickerRow(et, kind))
        }
        root.addView(ScrollView(this).apply { addView(fields) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, px(8), 0, px(8))
        }
        buttons.addView(TextView(this).apply {
            text = "Cancel"
            textSize = 16f
            setTextColor(Color.DKGRAY)
            setPadding(px(20), px(12), px(20), px(12))
            setOnClickListener { hideFill() }
        })
        buttons.addView(TextView(this).apply {
            text = "Insert"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(px(28), px(12), px(28), px(12))
            background = GradientDrawable().apply {
                setColor(Color.rgb(63, 81, 181))
                cornerRadius = px(12).toFloat()
            }
            setOnClickListener { done() }
        })
        root.addView(buttons)

        done = {
            val vals = inputs.mapValues { it.value.text.toString().trim() }
            hideFill()
            onReady(merge(snippet, vals))
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,   // focusable: takes the keyboard
            PixelFormat.OPAQUE
        ).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        }
        runCatching { wm.addView(root, lp) }.onSuccess {
            fillPanel = root
            val first = inputs.values.first()
            first.post {
                first.requestFocus()
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(first, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /** Fields labelled "Date" / "Time" (or "... Date", "Start Time") get a calendar or clock picker. */
    private fun pickerKind(label: String): Int {
        val w = label.lowercase().split(' ', '-', '_')
        return when {
            "date" in w -> 1
            "time" in w -> 2
            else -> 0
        }
    }

    private fun pickerRow(et: EditText, kind: Int): View {
        val themed = android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Light)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toggle = TextView(this).apply {
            text = if (kind == 1) "\uD83D\uDCC5  Pick a date" else "\uD83D\uDD52  Pick a time"
            textSize = 15f
            setTextColor(Color.rgb(63, 81, 181))
            setPadding(px(4), px(10), px(4), px(10))
        }
        box.addView(toggle)
        val cal = java.util.Calendar.getInstance()
        fun fmtDate(): String {
            val sameYear = cal.get(java.util.Calendar.YEAR) == java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            return java.text.SimpleDateFormat(if (sameYear) "EEEE d MMMM" else "EEEE d MMMM yyyy", java.util.Locale.UK)
                .format(cal.time)
        }
        fun fmtTime(): String =
            java.text.SimpleDateFormat("h:mma", java.util.Locale.UK).format(cal.time).lowercase()
        var picker: View? = null
        toggle.setOnClickListener {
            picker?.let { box.removeView(it); picker = null; return@setOnClickListener }
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(et.windowToken, 0)
            val v: View = if (kind == 1) {
                android.widget.DatePicker(themed).also { dp ->
                    dp.init(
                        cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH),
                        cal.get(java.util.Calendar.DAY_OF_MONTH)
                    ) { _, y, m, d -> cal.set(y, m, d); et.setText(fmtDate()) }
                }
            } else {
                android.widget.TimePicker(themed).also { tp ->
                    tp.setIs24HourView(false)
                    tp.hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                    tp.minute = cal.get(java.util.Calendar.MINUTE)
                    tp.setOnTimeChangedListener { _, h, m ->
                        cal.set(java.util.Calendar.HOUR_OF_DAY, h); cal.set(java.util.Calendar.MINUTE, m)
                        et.setText(fmtTime())
                    }
                }
            }
            picker = v
            box.addView(v)
            if (et.text.isNullOrBlank()) et.setText(if (kind == 1) fmtDate() else fmtTime())
        }
        return box
    }

    private fun hideFill() {
        fillPanel?.let {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            runCatching { wm.removeView(it) }
        }
        fillPanel = null
    }

    // ===== picker panel =====================================================================

    @SuppressLint("ClickableViewAccessibility")
    private fun openPanel() {
        val node = focusedEditable() ?: return
        hidePanel()
        hideBar()
        Store.load(this)

        val corner = Store.corner(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(10), px(10), px(10), px(10))
            background = GradientDrawable().apply {
                setColor(uiBg)
                cornerRadius = px(16).toFloat()
                setStroke(px(1), Color.rgb(210, 213, 224))
            }
            elevation = px(8).toFloat()
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(
            TextView(this).apply {
                text = "Snippets"
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(uiPrimary)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val selTxtPanel = selectionOf(node, node.textSelectionStart, node.textSelectionEnd)
        header.addView(TextView(this).apply {
            text = "\uFF0B"   // save the selected text as a new snippet
            textSize = 20f
            setTextColor(uiPrimary)
            setPadding(px(12), 0, px(4), 0)
            setOnClickListener { saveSelection(selTxtPanel) }
        })
        header.addView(TextView(this).apply {
            text = "\u2699"
            textSize = 20f
            setTextColor(uiPrimary)
            setPadding(px(12), 0, px(4), 0)
            setOnClickListener { openSettings() }
        })
        header.addView(TextView(this).apply {
            text = "✕"
            textSize = 18f
            setTextColor(uiPrimary)
            setPadding(px(12), 0, px(4), 0)
            setOnClickListener { hidePanel() }
        })
        root.addView(header)

        var selected: String? = null
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
        root.addView(chipScroll)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        lateinit var fill: () -> Unit

        lateinit var buildChips: () -> Unit
        buildChips = { groupChips(chips, selected) { selected = it; buildChips(); fill() } }
        buildChips()

        fill = {
            list.removeAllViews()
            val shown = Store.ranked(this, Store.active().filter { inGroup(it.group, selected) })
            if (shown.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "No snippets yet. Add some in the app."
                    setTextColor(uiSub)
                    setPadding(px(4), px(16), px(4), px(16))
                })
            }
            shown.forEach { s ->
                list.addView(
                    snippetCard(s, 1, false,
                        onLong = { Store.togglePin(this@SnippetService, s); fill() }) {
                        hidePanel()
                        Store.bump(this@SnippetService, s)
                        if (needsPin(s)) insertAfterPin(node, s) else insertWithFields(node, s.text)
                    },
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) }
                )
            }
        }
        fill()

        root.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) hidePanel()
            false
        }

        val dm = resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            (dm.widthPixels * 0.88).toInt(), (dm.heightPixels * 0.45).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = cornerGravity(corner)
            x = px(8); y = px(8)
        }
        runCatching { wm.addView(root, lp) }.onSuccess { panel = root; Haptics.tick(this) }
    }

    // Same look as the settings screen: indigo, soft grey page, white rounded cards.
    private val uiPrimary = Color.rgb(63, 81, 181)
    private val uiBg = Color.rgb(243, 244, 248)
    private val uiInk = Color.rgb(27, 31, 42)
    private val uiSub = Color.rgb(107, 114, 128)

    private fun pill(t: String, fg: Int, bgc: Int) = TextView(this).apply {
        text = t
        textSize = 12f
        setTextColor(fg)
        setPadding(px(8), px(2), px(8), px(2))
        background = GradientDrawable().apply { setColor(bgc); cornerRadius = px(8).toFloat() }
    }

    /** One snippet as a white rounded card: name, trigger and group pills, then a preview. */
    private fun snippetCard(s: Snippet, previewLines: Int, showGroup: Boolean, onLong: () -> Unit, onClick: () -> Unit): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(14).toFloat() }
            setPadding(px(14), px(11), px(14), px(11))
            setOnClickListener { onClick() }
            setOnLongClickListener { onLong(); true }
        }
        c.addView(TextView(this).apply {
            text = (if (Store.isPinned(this@SnippetService, s)) "\u2605 " else "") + s.abbr.ifBlank { "(no name)" }
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(uiInk)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val hasGroup = showGroup && s.group.isNotBlank()
        if (s.trigger.isNotBlank() || hasGroup) {
            val pills = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, px(4), 0, px(2))
            }
            if (s.trigger.isNotBlank()) pills.addView(
                pill(Store.shortTrigger(this, s), uiPrimary, Color.rgb(232, 235, 250)),
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = px(6) }
            )
            if (hasGroup) pills.addView(pill(s.group, uiSub, Color.rgb(238, 239, 243)))
            c.addView(pills)
        }
        c.addView(TextView(this).apply {
            text = shownText(s).replace("\n", " ")
            textSize = 13f
            setTextColor(uiSub)
            maxLines = previewLines
            ellipsize = TextUtils.TruncateAt.END
        })
        return c
    }

    private fun inGroup(g: String, sel: String?) =
        sel == null || g.trim() == sel || g.trim().startsWith("$sel/")

    /** Chips for top-level groups; a selected group with sub-groups ("Email/Work") shows them after it. */
    private fun groupChips(chips: LinearLayout, selected: String?, onPick: (String?) -> Unit) {
        chips.removeAllViews()
        val groups = Store.active().map { it.group.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        fun add(label: String, g: String?) {
            val on = g == selected
            chips.addView(TextView(this).apply {
                text = if (on) "\u25CF $label" else label   // dot as well as fill, not colour alone
                setTextColor(if (on) Color.WHITE else uiInk)
                if (on) setTypeface(typeface, Typeface.BOLD)
                setPadding(px(14), px(7), px(14), px(7))
                background = GradientDrawable().apply {
                    setColor(if (on) uiPrimary else Color.WHITE); cornerRadius = px(16).toFloat()
                    if (!on) setStroke(px(1), Color.rgb(210, 213, 224))
                }
                setOnClickListener { onPick(g) }
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, px(6), px(6), px(6)) })
        }
        add("All", null)
        val tops = groups.map { it.substringBefore('/') }.distinct()
        val selTop = selected?.substringBefore('/')
        tops.forEach { add(it, it) }
        if (selTop != null) groups.filter { it.startsWith("$selTop/") }.forEach { add("\u203A " + it.substringAfter('/'), it) }
    }

    private fun selectionOf(node: AccessibilityNodeInfo, a0: Int, b0: Int): String {
        val t = node.text?.toString() ?: return ""
        val a = minOf(a0, b0); val b = maxOf(a0, b0)
        return if (a >= 0 && b > a && b <= t.length) t.substring(a, b) else ""
    }

    private fun saveSelection(sel: String) {
        if (sel.isBlank()) {
            android.widget.Toast.makeText(this, "Select some text in the field first, then open this.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        hideFull(); hidePanel(); hideBar()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("prefill", sel))
    }

    private fun openSettings() {
        hideFull(); hidePanel(); hideBar()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    // ===== insertion from the picker panel ==================================================

    private fun insert(node: AccessibilityNodeInfo, snippet0: String, fs: Int = -1, fe: Int = -1) {
        val (snippet, cp) = Tokens.resolve(this, snippet0)
        node.refresh()
        val cur = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
        var s = node.textSelectionStart
        var e = node.textSelectionEnd
        if (fs >= 0 && fe >= 0) { s = fs; e = fe }   // cursor saved before the search opened
        if (s < 0 || e < 0) { s = cur.length; e = cur.length }
        val a = minOf(s, e).coerceIn(0, cur.length)
        val b = maxOf(s, e).coerceIn(0, cur.length)
        val out = cur.substring(0, a) + snippet + cur.substring(b)

        ignoreUntil = System.currentTimeMillis() + 400
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val pos = if (cp >= 0) a + cp else a + snippet.length
            val sel = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        } else {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("snippet", snippet))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }
}
