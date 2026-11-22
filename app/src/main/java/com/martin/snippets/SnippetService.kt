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
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.Gravity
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
    private var panel: View? = null

    // typed-trigger suggestion bar
    private var bar: View? = null
    private var barStart = -1
    private var barCursor = -1
    private var barTrig = ""
    private var ignoreUntil = 0L

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        Store.load(this)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        hidePanel(); hideTrigger(); hideBar()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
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
                    replace(node, text, m.first, cur, m.second[i].text, "")
                    hideBar()
                    return
                }
            }
        }

        // 2. a space or punctuation after a single-variant trigger expands it
        if (Store.autoExpand(this) && (last.isWhitespace() || last in ".,;:!?")) {
            val m = Store.matchAtEnd(this, before.dropLast(1))
            if (m != null && m.second.size == 1) {
                replace(node, text, m.first, cur, m.second[0].text, last.toString())
                hideBar()
                return
            }
        }

        // 3. otherwise show the permutations for a trigger being typed
        val m = Store.matchAtEnd(this, before)
        if (m != null && (m.second.size >= 2 || !Store.autoExpand(this))) {
            showBar(node, m.first, cur, before.substring(m.first), m.second)
        } else {
            hideBar()
        }
    }

    private fun replace(
        node: AccessibilityNodeInfo, text: String, start: Int, end: Int,
        repl: String, suffix: String
    ) {
        val out = text.substring(0, start) + repl + suffix + text.substring(end)
        val pos = start + repl.length + suffix.length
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
        node: AccessibilityNodeInfo, start: Int, cur: Int, trig: String, list: List<Snippet>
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
        val hint = if (list.size <= 9) "type 1-${list.size} or tap" else "type 1-9 or tap"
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
                text = s.text.replace("\n", " ")
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                textSize = 15f
                setTextColor(Color.BLACK)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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
            px(30) + shown * px(38) + px(12),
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
        if (ok) replace(node, text, barStart, cur, s.text, "")
        hideBar()
    }

    // ===== corner swipe trigger =============================================================

    @SuppressLint("ClickableViewAccessibility")
    private fun showTrigger() {
        val corner = Store.corner(this)
        if (trigger != null && triggerCorner == corner) return
        hideTrigger()

        val v = View(this)
        v.background = GradientDrawable().apply {
            setColor(Color.argb(50, 120, 120, 120))
            cornerRadius = px(10).toFloat()
        }

        var sx = 0f
        var sy = 0f
        var fired = false
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; fired = false }
                MotionEvent.ACTION_MOVE -> if (!fired) {
                    val dx = ev.rawX - sx
                    val dy = ev.rawY - sy
                    val right = corner == 1 || corner == 3
                    val bottom = corner >= 2
                    val inX = if (right) -dx else dx
                    val inY = if (bottom) -dy else dy
                    if (inX + inY > px(56)) { fired = true; openPanel() }
                }
            }
            true
        }

        val lp = WindowManager.LayoutParams(
            px(48), px(48),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = cornerGravity(corner) }

        runCatching { wm.addView(v, lp) }.onSuccess {
            trigger = v
            triggerCorner = corner
        }
    }

    private fun hideTrigger() {
        trigger?.let { runCatching { wm.removeView(it) } }
        trigger = null
        triggerCorner = -1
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
                setColor(Color.WHITE)
                cornerRadius = px(16).toFloat()
                setStroke(px(1), Color.LTGRAY)
            }
            elevation = px(8).toFloat()
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(
            TextView(this).apply {
                text = "Snippets"
                textSize = 16f
                setTextColor(Color.BLACK)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(TextView(this).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.DKGRAY)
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

        fun chip(label: String, group: String?) {
            chips.addView(TextView(this).apply {
                text = label
                setTextColor(Color.BLACK)
                setPadding(px(12), px(6), px(12), px(6))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(230, 230, 235))
                    cornerRadius = px(14).toFloat()
                }
                setOnClickListener { selected = group; fill() }
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, px(6), px(6), px(6)) })
        }
        chip("All", null)
        Store.items.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
            .forEach { chip(it, it) }

        fill = {
            list.removeAllViews()
            val shown = Store.items.filter { selected == null || it.group == selected }
            if (shown.isEmpty()) {
                list.addView(TextView(this).apply {
                    text = "No snippets yet. Add some in the app."
                    setPadding(px(4), px(16), px(4), px(16))
                })
            }
            shown.forEach { s ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(px(8), px(10), px(8), px(10))
                    setOnClickListener { insert(node, s.text); hidePanel() }
                }
                row.addView(TextView(this).apply {
                    text = s.abbr
                    textSize = 15f
                    setTextColor(Color.BLACK)
                    setTypeface(typeface, Typeface.BOLD)
                })
                row.addView(TextView(this).apply {
                    text = s.text.replace("\n", " ")
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(Color.GRAY)
                })
                list.addView(row)
                list.addView(View(this).apply { setBackgroundColor(Color.rgb(235, 235, 235)) },
                    LinearLayout.LayoutParams(-1, px(1)))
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
        runCatching { wm.addView(root, lp) }.onSuccess { panel = root }
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    // ===== insertion from the picker panel ==================================================

    private fun insert(node: AccessibilityNodeInfo, snippet: String) {
        node.refresh()
        val cur = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
        var s = node.textSelectionStart
        var e = node.textSelectionEnd
        if (s < 0 || e < 0) { s = cur.length; e = cur.length }
        val a = minOf(s, e).coerceIn(0, cur.length)
        val b = maxOf(s, e).coerceIn(0, cur.length)
        val out = cur.substring(0, a) + snippet + cur.substring(b)

        ignoreUntil = System.currentTimeMillis() + 400
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, out)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val pos = a + snippet.length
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
