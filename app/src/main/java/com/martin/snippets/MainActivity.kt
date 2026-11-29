package com.martin.snippets

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    // palette
    private val primary = Color.rgb(63, 81, 181)
    private val bg = Color.rgb(243, 244, 248)
    private val ink = Color.rgb(27, 31, 42)
    private val sub = Color.rgb(107, 114, 128)
    private val line = Color.rgb(237, 238, 242)
    private val ok = Color.rgb(46, 125, 50)
    private val bad = Color.rgb(198, 40, 40)

    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var statusHint: TextView
    private lateinit var enableBtn: Button
    private lateinit var modeVal: TextView
    private lateinit var sideVal: TextView
    private lateinit var sizeVal: TextView
    private lateinit var cornerVal: TextView
    private lateinit var cornerOpenVal: TextView
    private lateinit var typingSwitch: Switch
    private lateinit var autoSwitch: Switch
    private lateinit var syncVal: TextView
    private lateinit var countLabel: TextView
    private lateinit var list: LinearLayout
    private lateinit var search: EditText

    private val reqImport = 1
    private val reqTree = 3
    private val reqFdb = 4
    private val reqWords = 5
    private val reqBackup = 6
    private val reqRestore = 7
    private val reqZip = 8
    private var zipLocked = false
    private lateinit var prefixSwitch: Switch
    private lateinit var wordsSwitch: Switch
    private lateinit var hapticSwitch: Switch
    private lateinit var skipVal: TextView
    private lateinit var gamesSwitch: Switch
    private lateinit var wordsVal: TextView
    private lateinit var fdbVal: TextView

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(r).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = primary

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        // header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(primary)
            setPadding(px(20), px(18), px(20), px(20))
        }
        header.addView(TextView(this).apply {
            text = "FastKeys Android"
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        header.addView(TextView(this).apply {
            text = "Your text snippets, one swipe away in any app"
            textSize = 13f
            setTextColor(Color.argb(200, 255, 255, 255))
        })
        root.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(16), px(16), px(32))
        }

        // ---- status card
        val status = card()
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), px(16), px(16), px(8))
        }
        statusDot = View(this)
        statusRow.addView(statusDot, LinearLayout.LayoutParams(px(12), px(12)).apply { rightMargin = px(12) })
        statusText = TextView(this).apply {
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ink)
        }
        statusRow.addView(statusText)
        status.addView(statusRow)
        statusHint = TextView(this).apply {
            textSize = 13f
            setTextColor(sub)
            setPadding(px(16), 0, px(16), px(12))
        }
        status.addView(statusHint)
        enableBtn = primaryButton("Turn on in Accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        status.addView(enableBtn, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(px(16), 0, px(16), px(16))
        })
        body.addView(status)

        // ---- triggers
        body.addView(sectionLabel("TRIGGERS"))
        val trig = card()
        modeVal = valueRow(trig, "Swipe trigger") { pickMode() }
        trig.addView(divider())
        sideVal = valueRow(trig, "Edge tab side") { pickSide() }
        trig.addView(divider())
        sizeVal = valueRow(trig, "Edge tab size") { pickSize() }
        trig.addView(divider())
        cornerVal = valueRow(trig, "Corner square") { pickCorner() }
        trig.addView(divider())
        cornerOpenVal = valueRow(trig, "Corner swipe opens") { pickCornerOpens() }
        body.addView(trig)
        body.addView(note("Tip: touch and hold the tab or square, then drag to move it."))

        // ---- typing
        body.addView(sectionLabel("TYPING"))
        val typing = card()
        typingSwitch = switchRow(
            typing, "Typed-trigger suggestions",
            "Show numbered choices while you type a trigger"
        ) { Store.setTyping(this, it) }
        typing.addView(divider())
        autoSwitch = switchRow(
            typing, "Auto-expand on space",
            "Master switch for snippets marked auto-expand (autocorrect style)"
        ) { Store.setAutoExpand(this, it) }
        typing.addView(divider())
        prefixSwitch = switchRow(
            typing, "Hide group prefix on triggers",
            "Show contact-phone as phone in lists (only when the trigger starts with its group name)"
        ) { Store.setHidePrefix(this, it); refresh() }
        typing.addView(divider())
        hapticSwitch = switchRow(
            typing, "Haptic feedback",
            "A short buzz when the app or picker opens and when you move the tab or square"
        ) { Store.setHaptics(this, it) }
        typing.addView(divider())
        wordsSwitch = switchRow(
            typing, "Word suggestions",
            "Offer completions for the word you are typing (off by default)"
        ) { Store.setWordsOn(this, it) }
        typing.addView(divider())
        wordsVal = valueRow(typing, "Word list file (.txt)") {
            if (Store.wordlistUri(this) != null) {
                AlertDialog.Builder(this).setTitle("Word list")
                    .setItems(arrayOf("Choose a different file", "Stop using it")) { _, i ->
                        if (i == 0) pickWords() else { Store.setWordlistUri(this, null); refresh() }
                    }.show()
            } else pickWords()
        }
        body.addView(typing)
        body.addView(note("Word suggestions use your list (one word per line, e.g. FastKeys's English Common Words.txt) plus words from your unlocked snippets. Locked snippets are never used."))

        // ---- apps to skip
        body.addView(sectionLabel("APPS TO SKIP"))
        val skip = card()
        skipVal = valueRow(skip, "Don't run in these apps") { pickSkipApps() }
        skip.addView(divider())
        actionRow(skip, "Skip the app I was just in") {
            val p = Store.appPkg
            if (p.isBlank()) Toast.makeText(this, "Open the picker in that app first.", Toast.LENGTH_LONG).show()
            else { Store.setSkipped(this, Store.skipped(this) + p); refresh(); Toast.makeText(this, "Skipping $p", Toast.LENGTH_SHORT).show() }
        }
        skip.addView(divider())
        gamesSwitch = switchRow(
            skip, "Skip games",
            "Never show the tab, square or suggestions in apps Android lists as games"
        ) { Store.setSkipGames(this, it) }
        body.addView(skip)
        body.addView(note("In a skipped app nothing is shown and nothing you type is read."))

        // ---- data
        body.addView(sectionLabel("DATA"))
        val data = card()
        actionRow(data, "Import CSV") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                }, reqImport
            )
        }
        data.addView(divider())
        syncVal = valueRow(data, "Sync folder") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }, reqTree)
        }
        data.addView(divider())
        actionRow(data, "Export for FastKeys (Excel files in a zip)") { exportZip() }
        data.addView(divider())
        actionRow(data, "Back up settings") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "fastkeys-android-backup.json")
            }, reqBackup)
        }
        data.addView(divider())
        actionRow(data, "Restore settings") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            }, reqRestore)
        }
        data.addView(divider())
        fdbVal = valueRow(data, "FastKeys file (.fdb)") {
            if (Store.fdbUri(this) != null) {
                AlertDialog.Builder(this).setTitle("FastKeys file")
                    .setItems(arrayOf("Choose a different file", "Stop reading it")) { _, i ->
                        if (i == 0) pickFdb() else { Store.setFdbUri(this, null); Store.load(this); refresh() }
                    }.show()
            } else pickFdb()
        }
        body.addView(data)

        // ---- locked snippets (PIN)
        body.addView(sectionLabel("LOCKED SNIPPETS"))
        val lockCard = card()
        actionRow(lockCard, "Set or change PIN") { pinDialog() }
        lockCard.addView(divider())
        actionRow(lockCard, "Choose what is locked…") { lockRulesDialog() }
        lockCard.addView(divider())
        actionRow(lockCard, "Lock now") {
            Store.lock(); Toast.makeText(this, "Locked.", Toast.LENGTH_SHORT).show()
        }
        body.addView(lockCard)

        // ---- snippets
        countLabel = sectionLabel("SNIPPETS")
        body.addView(countLabel)
        body.addView(primaryButton("+  Add snippet") { edit(null) }, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = px(10)
        })
        search = EditText(this).apply {
            hint = "Search your snippets"
            setSingleLine()
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(sub)
            background = round(Color.WHITE, 12)
            setPadding(px(14), px(12), px(14), px(12))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { renderList() }
            override fun afterTextChanged(s: Editable?) {}
        })
        body.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)

        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        handlePrefill(intent)
        Haptics.tick(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePrefill(intent)
    }

    private fun handlePrefill(i: Intent?) {
        val t = i?.getStringExtra("prefill") ?: return
        i.removeExtra("prefill")
        edit(null, t)
    }

    override fun onResume() {
        super.onResume()
        Store.load(this)
        refresh()
    }

    // ===== small UI builders ================================================================

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = round(Color.WHITE, 16)
        elevation = px(1).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) }
    }

    private fun sectionLabel(t: String) = TextView(this).apply {
        text = t
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(sub)
        letterSpacing = 0.08f
        setPadding(px(6), px(18), 0, px(8))
    }

    private fun note(t: String) = TextView(this).apply {
        text = t
        textSize = 12f
        setTextColor(sub)
        setPadding(px(6), px(2), px(6), 0)
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(line)
        layoutParams = LinearLayout.LayoutParams(-1, px(1)).apply { leftMargin = px(16) }
    }

    private fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(Color.WHITE)
        background = round(primary, 12)
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun tappable(v: View, onClick: () -> Unit) {
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        v.foreground = ta.getDrawable(0)
        ta.recycle()
        v.isClickable = true
        v.setOnClickListener { onClick() }
    }

    private fun rowBase() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(16), px(14), px(16), px(14))
    }

    private fun titleView(t: String) = TextView(this).apply {
        text = t
        textSize = 16f
        setTextColor(ink)
    }

    /** A row with the title on the left and the current value on the right. Returns the value view. */
    private fun valueRow(parent: LinearLayout, title: String, onClick: () -> Unit): TextView {
        val r = rowBase()
        r.addView(titleView(title), LinearLayout.LayoutParams(0, -2, 1f))
        val v = TextView(this).apply {
            textSize = 14f
            setTextColor(primary)
            gravity = Gravity.END
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        r.addView(v, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(12) })
        tappable(r, onClick)
        parent.addView(r)
        return v
    }

    private fun actionRow(parent: LinearLayout, title: String, onClick: () -> Unit) {
        val r = rowBase()
        r.addView(titleView(title), LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(TextView(this).apply { text = "›"; textSize = 20f; setTextColor(sub) })
        tappable(r, onClick)
        parent.addView(r)
    }

    private fun switchRow(parent: LinearLayout, title: String, desc: String, onChange: (Boolean) -> Unit): Switch {
        val r = rowBase()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(titleView(title))
        col.addView(TextView(this).apply { text = desc; textSize = 12f; setTextColor(sub) })
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val sw = Switch(this)
        r.addView(sw)
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        parent.addView(r)
        return sw
    }

    private fun pill(t: String, fg: Int, bgc: Int) = TextView(this).apply {
        text = t
        textSize = 12f
        setTextColor(fg)
        background = round(bgc, 10)
        setPadding(px(8), px(2), px(8), px(2))
    }

    // ===== state ============================================================================

    private fun serviceEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return s?.contains(packageName) == true
    }

    /** Tick the apps the service should ignore. Lists apps that have a launcher icon. */
    /** One Excel file per group, zipped. Locked snippets are left out unless the PIN is entered. */
    private fun exportZip() {
        fun launch(withLocked: Boolean) {
            zipLocked = withLocked
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, "FastKeys-export.zip")
            }, reqZip)
        }
        val locked = Export.lockedCount()
        if (locked == 0) { launch(false); return }
        AlertDialog.Builder(this)
            .setTitle("Locked snippets")
            .setMessage("$locked snippets are locked. Their text would be readable in the export file.")
            .setNeutralButton("Cancel", null)
            .setNegativeButton("Leave them out") { _, _ -> launch(false) }
            .setPositiveButton("Include (PIN)") { _, _ ->
                if (!Store.hasPin(this)) { Toast.makeText(this, "Set a PIN first.", Toast.LENGTH_LONG).show(); return@setPositiveButton }
                val et = EditText(this).apply {
                    hint = "PIN"
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    filters = arrayOf(android.text.InputFilter.LengthFilter(4))
                }
                AlertDialog.Builder(this).setTitle("Enter your PIN").setView(et)
                    .setPositiveButton("Export") { _, _ ->
                        if (Store.checkPin(this, et.text.toString())) launch(true)
                        else Toast.makeText(this, "Wrong PIN. Nothing exported.", Toast.LENGTH_LONG).show()
                    }.setNegativeButton("Cancel", null).show()
            }.show()
    }

    private fun pickSkipApps() {
        val pm = packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        val have = Store.skipped(this)
        // keep skipped packages that are not in the launcher list (e.g. hidden or removed apps)
        val extra = have.filter { p -> apps.none { it.first == p } }
        val all = apps + extra.map { it to it }
        val checked = BooleanArray(all.size) { all[it].first in have }
        AlertDialog.Builder(this)
            .setTitle("Don't run in these apps")
            .setMultiChoiceItems(all.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Save") { _, _ ->
                Store.setSkipped(this, all.indices.filter { checked[it] }.map { all[it].first }.toSet())
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickWords() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }, reqWords)
    }

    private fun pickFdb() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }, reqFdb)
    }

    private fun refresh() {
        val on = serviceEnabled()
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (on) ok else bad)
        }
        statusText.text = if (on) "FastKeys Android is on" else "FastKeys Android is off"
        statusHint.text = if (on) "Tap into any text field, then swipe in from the tab or square."
        else "Turn it on in Accessibility settings. If the switch is greyed out: Settings, Apps, FastKeys Android, ⋮ menu, Allow restricted settings."
        enableBtn.visibility = if (on) View.GONE else View.VISIBLE

        val modes = arrayOf("Corner square only", "Edge tab only", "Corner + edge tab")
        val corners = arrayOf("Top left", "Top right", "Bottom left", "Bottom right")
        modeVal.text = modes[Store.triggerMode(this)]
        sizeVal.text = arrayOf("Small", "Medium", "Large")[Store.edgeSize(this)]
        sideVal.text = if (Store.edgeSide(this) == 1) "Right" else "Left"
        cornerVal.text = corners[Store.corner(this)]
        cornerOpenVal.text = if (Store.cornerFull(this)) "Full-screen search" else "Compact list"
        fdbVal.text = if (Store.fdbUri(this) != null) "${Store.fdbCount()} snippets" else "Not set"
        syncVal.text = if (Store.syncUri(this) != null) "Syncing" else "Not set"

        typingSwitch.isChecked = Store.typing(this)
        autoSwitch.isChecked = Store.autoExpand(this)
        wordsSwitch.isChecked = Store.wordsOn(this)
        hapticSwitch.isChecked = Store.haptics(this)
        prefixSwitch.isChecked = Store.hidePrefix(this)
        gamesSwitch.isChecked = Store.skipGames(this)
        skipVal.text = Store.skipped(this).size.let { if (it == 0) "None" else "$it apps" }
        wordsVal.text = if (Store.wordlistUri(this) != null) "In use" else "Not set"
        renderList()
    }

    private fun renderList() {
        val q = search.text.toString().trim().lowercase()
        val shown = Store.visible().filter {
            q.isEmpty() || (it.abbr + " " + it.trigger + " " + it.group).lowercase().contains(q)
        }
        countLabel.text = "SNIPPETS  ·  ${Store.visible().size}"
        list.removeAllViews()
        if (shown.isEmpty()) {
            list.addView(TextView(this).apply {
                text = if (Store.items.isEmpty()) "No snippets yet. Import a CSV or add one." else "Nothing matches."
                textSize = 14f
                setTextColor(sub)
                setPadding(px(6), px(8), px(6), px(8))
            })
            return
        }
        shown.forEach { s ->
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = round(Color.WHITE, 14)
                setPadding(px(14), px(12), px(14), px(12))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(8) }
            }
            c.addView(TextView(this).apply {
                text = if (s.abbr.isBlank()) "(no name)" else s.abbr
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ink)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (s.trigger.isNotBlank() || s.group.isNotBlank()) {
                val pills = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, px(4), 0, px(2))
                }
                if (s.trigger.isNotBlank()) pills.addView(
                    pill(Store.shortTrigger(this, s), primary, Color.rgb(232, 235, 250)),
                    LinearLayout.LayoutParams(-2, -2).apply { rightMargin = px(6) }
                )
                if (s.group.isNotBlank()) pills.addView(pill(s.group, sub, Color.rgb(238, 239, 243)))
                c.addView(pills)
            }
            c.addView(TextView(this).apply {
                text = s.text.replace("\n", " ")
                textSize = 13f
                setTextColor(sub)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            tappable(c) {
                if (s.fk) Toast.makeText(this, "From FastKeys. Edit it there and it updates here.", Toast.LENGTH_LONG).show()
                else edit(s)
            }
            list.addView(c)
        }
    }

    // ===== dialogs ==========================================================================

    private fun pickMode() {
        AlertDialog.Builder(this)
            .setTitle("Swipe trigger")
            .setItems(arrayOf("Corner square only", "Edge tab only", "Corner + edge tab")) { _, i ->
                Store.setTriggerMode(this, i); refresh()
            }.show()
    }

    private fun pickSize() {
        AlertDialog.Builder(this)
            .setTitle("Edge tab size")
            .setItems(arrayOf("Small", "Medium", "Large")) { _, i ->
                Store.setEdgeSize(this, i); Store.setEdgeY(this, -1); refresh()
            }.show()
    }

    private fun pickSide() {
        AlertDialog.Builder(this)
            .setTitle("Edge tab side")
            .setItems(arrayOf("Left", "Right")) { _, i ->
                Store.setEdgeSide(this, i); Store.setEdgeY(this, -1); refresh()
            }.show()
    }

    private fun pickCorner() {
        AlertDialog.Builder(this)
            .setTitle("Corner square position")
            .setItems(arrayOf("Top left", "Top right", "Bottom left", "Bottom right")) { _, i ->
                Store.setCorner(this, i); refresh()
            }.show()
    }

    private fun pickCornerOpens() {
        AlertDialog.Builder(this)
            .setTitle("Corner swipe opens")
            .setItems(arrayOf("Compact list", "Full-screen search")) { _, i ->
                Store.setCornerFull(this, i == 1); refresh()
            }.show()
    }

    private fun lockRulesDialog() {
        fun box(h: String, v: String) = EditText(this).apply { hint = h; setText(v) }
        val pre = box("Trigger prefixes, e.g. secret-, bank-", Store.lockPrefixText(this))
        val grp = box("Groups, e.g. Banking, Private", Store.lockGroupText(this))
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(TextView(this@MainActivity).apply { text = "Snippets whose trigger starts with:"; textSize = 13f })
            addView(pre)
            addView(TextView(this@MainActivity).apply { text = "Snippets in these groups:"; textSize = 13f; setPadding(0, px(12), 0, 0) })
            addView(grp)
            addView(TextView(this@MainActivity).apply {
                text = "Separate entries with commas. Anything matching needs your PIN. You can also tick Locked on a single snippet."
                textSize = 12f; setPadding(0, px(12), 0, 0)
            })
        }
        AlertDialog.Builder(this).setTitle("Locked snippets").setView(form)
            .setPositiveButton("Save") { _, _ ->
                Store.setLockRules(this, pre.text.toString().trim(), grp.text.toString().trim())
                Store.save(this); refresh()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun pinDialog() {
        fun box(h: String) = EditText(this).apply {
            hint = h
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        }
        val cur = box("Current PIN"); val n1 = box("New 4-digit PIN"); val n2 = box("Repeat new PIN")
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            if (Store.hasPin(this@MainActivity)) addView(cur)
            addView(n1); addView(n2)
        }
        AlertDialog.Builder(this)
            .setTitle("PIN for locked snippets")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val p = n1.text.toString()
                val msg = when {
                    Store.hasPin(this) && !Store.checkPin(this, cur.text.toString()) -> "Current PIN is wrong."
                    p.length != 4 || !p.all { it.isDigit() } -> "The PIN must be 4 digits."
                    p != n2.text.toString() -> "The two PINs differ."
                    else -> { Store.setPin(this, p); "PIN saved." }
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun edit(s: Snippet?, prefill: String? = null) {
        val ab = EditText(this).apply { hint = "Name"; setText(s?.abbr ?: "") }
        val gr = EditText(this).apply { hint = "Group (optional; use / for sub-groups, e.g. Email/Work)"; setText(s?.group ?: "") }
        val tr = EditText(this).apply {
            hint = "Trigger to type (optional; same trigger on several snippets = numbered choices)"
            setText(s?.trigger ?: "")
        }
        val au = android.widget.CheckBox(this).apply {
            text = "Auto-expand when typed (autocorrect style)"
            isChecked = s?.auto ?: false
        }
        val lk = android.widget.CheckBox(this).apply {
            text = "Locked: needs PIN (once per 15 minutes)"
            isChecked = s?.sensitive ?: false
        }
        val tx = EditText(this).apply {
            hint = "Text to insert"
            minLines = 4
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(s?.text ?: prefill ?: "")
        }
        val ap = EditText(this).apply {
            hint = "Only in these apps (package names, comma-separated; blank = everywhere)"
            setText(s?.apps ?: "")
        }
        val useApp = Button(this).apply {
            text = "Use the app I was just in"
            setOnClickListener {
                val p = Store.appPkg
                if (p.isBlank()) Toast.makeText(this@MainActivity, "Open the picker in that app first.", Toast.LENGTH_LONG).show()
                else ap.setText(if (ap.text.isBlank()) p else ap.text.toString().trim().trimEnd(',') + ", " + p)
            }
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(ab); addView(gr); addView(tr); addView(au); addView(lk); addView(ap); addView(useApp); addView(tx)
        }
        AlertDialog.Builder(this)
            .setTitle(if (s == null) "New snippet" else "Edit snippet")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val a = ab.text.toString().trim()
                val t = tx.text.toString()
                if (a.isEmpty() && t.isEmpty()) return@setPositiveButton
                if (s == null) Store.items.add(Snippet(a, t, gr.text.toString().trim(), tr.text.toString().trim(), au.isChecked, lk.isChecked).also { it.apps = ap.text.toString().trim() })
                else { s.abbr = a; s.text = t; s.group = gr.text.toString().trim(); s.trigger = tr.text.toString().trim(); s.auto = au.isChecked; s.sensitive = lk.isChecked; s.apps = ap.text.toString().trim() }
                Store.save(this); refresh()
            }
            .setNegativeButton("Cancel", null)
            .apply {
                if (s != null) setNeutralButton("Delete") { _, _ ->
                    Store.items.remove(s); Store.save(this@MainActivity); refresh()
                }
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            reqImport -> {
                val text = contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: return
                val n = Store.importCsv(this, text)
                Toast.makeText(this, "Imported $n snippets", Toast.LENGTH_SHORT).show()
            }
            reqZip -> {
                val n = contentResolver.openOutputStream(uri, "wt")?.use { Export.writeZip(this, it, zipLocked) } ?: 0
                zipLocked = false
                Toast.makeText(this, "Exported $n snippets. Import each file in FastKeys: Import > Microsoft Excel > New Tab.", Toast.LENGTH_LONG).show()
            }
            reqWords -> {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                Store.setWordlistUri(this, uri.toString())
                Store.load(this)
                Toast.makeText(this, "Word list set", Toast.LENGTH_SHORT).show()
            }
            reqBackup -> {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(Store.backupJson(this).toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "Backup saved. It does not include your PIN.", Toast.LENGTH_LONG).show()
            }
            reqRestore -> {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
                Toast.makeText(
                    this,
                    if (Store.restoreJson(this, text)) "Settings restored" else "That is not a FastKeys Android backup",
                    Toast.LENGTH_LONG
                ).show()
            }
            reqFdb -> {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                Store.setFdbUri(this, uri.toString())
                Store.load(this)
                if (Store.fdbCount() == 0)
                    Toast.makeText(this, "No snippets found. Is that the FastKeys settings file?", Toast.LENGTH_LONG).show()
            }
            reqTree -> {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                Store.setSyncUri(this, uri.toString())
                Store.load(this)   // pulls a newer remote file if one exists
                Store.save(this)   // and makes sure the folder has a copy
            }
        }
        refresh()
    }
}
