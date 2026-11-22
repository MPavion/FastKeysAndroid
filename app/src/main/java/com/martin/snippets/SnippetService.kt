package com.martin.snippets

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SnippetService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private var trigger: View? = null
    private var triggerCorner = -1
    private var panel: View? = null

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        hidePanel(); hideTrigger()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (focusedEditable() != null) showTrigger() else { hideTrigger(); hidePanel() }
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

    // ---- corner trigger -------------------------------------------------------------------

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

    // ---- picker panel ---------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private fun openPanel() {
        val node = focusedEditable() ?: return
        hidePanel()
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

        // header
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

        // group chips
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
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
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

    // ---- insertion ------------------------------------------------------------------------

    private fun insert(node: AccessibilityNodeInfo, snippet: String) {
        node.refresh()
        val cur = if (node.isShowingHintText) "" else node.text?.toString() ?: ""
        var s = node.textSelectionStart
        var e = node.textSelectionEnd
        if (s < 0 || e < 0) { s = cur.length; e = cur.length }
        val a = minOf(s, e).coerceIn(0, cur.length)
        val b = maxOf(s, e).coerceIn(0, cur.length)
        val out = cur.substring(0, a) + snippet + cur.substring(b)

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
            // Fallback for fields that refuse SET_TEXT: paste via clipboard.
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("snippet", snippet))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }
}
