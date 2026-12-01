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
    private lateinit var phoneVal: TextView
    private lateinit var countNote: TextView

    private val reqImport = 1
    private val reqFdb = 4
    private val reqWords = 5
    private val reqBackup = 6
    private val reqRestore = 7
    private val reqZip = 8
    private var zipLocked = false
    private lateinit var prefixSwitch: Switch
    private lateinit var wordsSwitch: Switch
    private lateinit var hapticSwitch: Switch
    private lateinit var keyVal: TextView
    private lateinit var menuCreateSwitch: Switch
    private lateinit var menuInsertSwitch: Switch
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

        // ---- FastKeys file first: this is where most snippets come from
        body.addView(sectionLabel("YOUR SNIPPETS FILE"))
        val fdbCard = card()
        fdbVal = valueRow(fdbCard, "FastKeys file (.fdb)") {
            if (Store.fdbUri(this) != null) {
                AlertDialog.Builder(this).setTitle("FastKeys file")
                    .setItems(arrayOf("Choose a different file", "Stop reading it")) { _, i ->
                        if (i == 0) pickFdb() else { Store.setFdbUri(this, null); Store.load(this); refresh() }
                    }.show()
            } else pickFdb()
        }
        body.addView(fdbCard)
        body.addView(note("Choose your FastKeys settings file once. Press and hold any setting for a hint."))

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
        keyVal = valueRow(typing, "Short keyword prefix") { keyLettersDialog() }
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
        // ---- text selection menu entries
        body.addView(sectionLabel("TEXT SELECTION MENU"))
        val menuCard = card()
        menuCreateSwitch = switchRow(
            menuCard, "Create snippet",
            "Adds \"Create snippet\" when you select text in any app (look under the ⋮ or More menu)"
        ) { setMenuEntry("com.martin.snippets.CreateSnippetAlias", it) }
        menuCard.addView(divider())
        menuInsertSwitch = switchRow(
            menuCard, "Insert snippet",
            "Adds \"Insert snippet\" to the same menu. It opens the picker and replaces the selected text"
        ) { setMenuEntry("com.martin.snippets.InsertSnippetAlias", it) }
        body.addView(menuCard)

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
        body.addView(sectionLabel("SNIPPETS"))
        val snipCard = card()
        actionRow(snipCard, "+  Add snippet") { edit(null) }
        snipCard.addView(divider())
        phoneVal = valueRow(snipCard, "Added on this phone") { phoneSnippets() }
        body.addView(snipCard)
        countNote = note("")
        body.addView(countNote)

        // ---- help
        body.addView(sectionLabel("HELP"))
        val helpCard = card()
        actionRow(helpCard, "How to use the app") { helpDialog() }
        helpCard.addView(divider())
        actionRow(helpCard, "Typing a trigger") { helpDialog(1) }
        helpCard.addView(divider())
        actionRow(helpCard, "Locked snippets and the PIN") { helpDialog(2) }
        helpCard.addView(divider())
        actionRow(helpCard, "Placeholders like {date}") { helpDialog(3) }
        body.addView(helpCard)

        // ---- about
        body.addView(sectionLabel("ABOUT"))
        val aboutCard = card()
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        valueRow(aboutCard, "Version") {}.text = ver
        aboutCard.addView(divider())
        valueRow(aboutCard, "Made by") {}.text = "Martin Pavion"
        body.addView(aboutCard)
        body.addView(note("A text expander for Android. Type a short trigger, or swipe in from the edge or corner, and pick a snippet to insert."))
        body.addView(note("Privacy: everything stays on your phone. The app has no internet access and sends nothing anywhere. The accessibility service reads what you type only to match your triggers, and never stores it."))
        body.addView(note("Not affiliated with FastKeys or its makers. FastKeys is a trademark of its owners."))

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

    private val tips = mapOf(
        "FastKeys file (.fdb)" to "Your FastKeys settings file. Snippets are read from it and refresh when it changes. The app never edits it.",
        "Swipe trigger" to "How you open the snippet picker: a corner square, an edge tab, or both.",
        "Edge tab side" to "Which side of the screen the edge tab sits on.",
        "Edge tab size" to "Small, medium or large. Drag the tab up or down to move it.",
        "Corner square" to "Which corner has the swipe square.",
        "Corner swipe opens" to "Compact list for a quick pick, or full-screen search for everything.",
        "Short keyword prefix" to "A short prefix such as zz or x. Start a word with it and matching triggers appear as you type, e.g. zz shows every trigger starting zz.",
        "Word list file (.txt)" to "Optional list of words, one per line, used for word suggestions.",
        "Don't run in these apps" to "The app stays silent in the apps you choose, such as banking apps.",
        "Skip the app I was just in" to "Adds the last app you used to the skip list.",
        "Import CSV" to "Add snippets from a CSV file with name, text, group and trigger columns.",
        "Export for FastKeys (Excel files in a zip)" to "One Excel file per group, ready for FastKeys Import > Microsoft Excel.",
        "Back up settings" to "Saves your settings and phone-added snippets. The PIN is not included.",
        "Restore settings" to "Loads a backup made with Back up settings.",
        "Set or change PIN" to "A 4-digit PIN that unlocks locked snippets for 15 minutes.",
        "Choose what is locked…" to "Lock snippets by trigger prefix or by group. Nothing is locked by default.",
        "Lock now" to "Locks everything again straight away.",
        "Added on this phone" to "Snippets you added here. Tap one to edit or delete it. FastKeys snippets are edited in FastKeys.",
        "+  Add snippet" to "Create a snippet on this phone."
    )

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
        r.tooltipText = tips[title]
        tappable(r, onClick)
        parent.addView(r)
        return v
    }

    private fun actionRow(parent: LinearLayout, title: String, onClick: () -> Unit) {
        val r = rowBase()
        r.addView(titleView(title), LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(TextView(this).apply { text = "›"; textSize = 20f; setTextColor(sub) })
        r.tooltipText = tips[title]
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
        val mine = Store.items.count { !it.fk }
        phoneVal.text = mine.toString()
        countNote.text = "${Store.visible().size} snippets available (${Store.fdbCount()} from FastKeys, $mine added on this phone)."

        typingSwitch.isChecked = Store.typing(this)
        autoSwitch.isChecked = Store.autoExpand(this)
        wordsSwitch.isChecked = Store.wordsOn(this)
        hapticSwitch.isChecked = Store.haptics(this)
        keyVal.text = Store.keyLettersText(this).trim().ifEmpty { "Off" }
        menuCreateSwitch.isChecked = menuEntryOn("com.martin.snippets.CreateSnippetAlias")
        menuInsertSwitch.isChecked = menuEntryOn("com.martin.snippets.InsertSnippetAlias")
        prefixSwitch.isChecked = Store.hidePrefix(this)
        gamesSwitch.isChecked = Store.skipGames(this)
        skipVal.text = Store.skipped(this).size.let { if (it == 0) "None" else "$it apps" }
        wordsVal.text = if (Store.wordlistUri(this) != null) "In use" else "Not set"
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
        val pre = EditText(this).apply { hint = "e.g. secret-, bank-"; setText(Store.lockPrefixText(this@MainActivity)) }
        val chosen = Store.lockGroupText(this).split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        val chosenKeys = chosen.map { it.lowercase() }.toSet()
        val names = (Store.visible().map { it.group.trim() }.filter { it.isNotEmpty() } + chosen)
            .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
        val ticked = BooleanArray(names.size) { names[it].lowercase() in chosenKeys }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(TextView(this@MainActivity).apply { text = "Lock every snippet whose trigger starts with:"; textSize = 13f })
            addView(pre)
            addView(TextView(this@MainActivity).apply {
                text = "Separate with commas. You can also tick Locked on a single snippet."
                textSize = 12f; setPadding(0, px(8), 0, 0)
            })
        }
        AlertDialog.Builder(this).setTitle("Locked snippets").setView(form)
            .setPositiveButton("Next: groups") { _, _ ->
                val prefixes = pre.text.toString().trim()
                if (names.isEmpty()) {
                    Store.setLockRules(this, prefixes, ""); Store.save(this); refresh()
                    Toast.makeText(this, "No groups to choose from yet.", Toast.LENGTH_SHORT).show()
                } else AlertDialog.Builder(this).setTitle("Lock these groups")
                    .setMultiChoiceItems(names.toTypedArray(), ticked) { _, i, on -> ticked[i] = on }
                    .setPositiveButton("Save") { _, _ ->
                        val groups = names.filterIndexed { i, _ -> ticked[i] }.joinToString(", ")
                        Store.setLockRules(this, prefixes, groups); Store.save(this); refresh()
                    }.setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun menuEntryOn(cls: String) = when (packageManager.getComponentEnabledSetting(android.content.ComponentName(this, cls))) {
        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
        else -> true   // default = on, as set in the manifest
    }

    private fun setMenuEntry(cls: String, on: Boolean) {
        packageManager.setComponentEnabledSetting(
            android.content.ComponentName(this, cls),
            if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            android.content.pm.PackageManager.DONT_KILL_APP
        )
    }

    private fun keyLettersDialog() {
        val et = EditText(this).apply {
            hint = "e.g. zz, x"
            setText(Store.keyLettersText(this@MainActivity))
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(et)
            addView(TextView(this@MainActivity).apply {
                text = "Start a word with one of these and the snippets whose trigger begins with what you have typed pop up, most used first. Give your short triggers that prefix, e.g. zzname, zzaddress. Separate several with commas. Leave blank to turn this off."
                textSize = 12f; setPadding(0, px(10), 0, 0)
            })
        }
        AlertDialog.Builder(this).setTitle("Short keyword prefix").setView(form)
            .setPositiveButton("Save") { _, _ -> Store.setKeyLetters(this, et.text.toString().trim()); refresh() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun helpDialog(topic: Int = 0) {
        val (title, text) = when (topic) {
            1 -> "Typing a trigger" to "Type a snippet's trigger in any app and a bar appears with matches. Tap one to insert it.\n\nIf several snippets share a trigger, they show as numbered choices. Type the digit straight after the trigger, or tap a row.\n\nSnippets set to auto-expand replace the trigger as soon as you type it.\n\nTurn suggestions, auto-expand and word suggestions on or off under Typing.\n\nShort keyword prefix (such as zz): start a word with it and the triggers that match so far pop up as you type. Tap one to insert it.\n\nYou can also select text in any app and use Create snippet (saves it) or Insert snippet (opens the picker) from the text menu. Look under the ⋮ or More button. Both can be turned off under Text selection menu."
            2 -> "Locked snippets and the PIN" to "Set a 4-digit PIN, then choose what is locked: trigger prefixes, whole groups, or single snippets.\n\nLocked snippets are hidden from search and suggestions until you enter the PIN. One entry unlocks them for 15 minutes. Lock now locks them again straight away.\n\nThe PIN keeps casual eyes off. It is not encryption."
            3 -> "Placeholders" to "Use these in a snippet's text:\n\n{date} today's date (UK style); {date+7} or {date-1} for other days\n{time} the time now\n{day} the day of the week\n{datetime} date and time\n{clipboard} whatever you last copied\n{cursor} where the cursor ends up\n\nThey are filled in when the snippet is inserted."
            else -> "How to use the app" to "1. Turn the app on in Accessibility settings (the button at the top, if it shows).\n\n2. Choose your FastKeys file under Your snippets file. Your snippets appear straight away. You can also import a CSV or add snippets on this phone.\n\n3. In any app, swipe in from the edge tab or the corner square to open the picker, or just type a trigger.\n\n4. Under Apps to skip, choose apps where it should stay silent, such as banking apps.\n\nPress and hold any setting for a hint."
        }
        AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("Close", null).show()
    }

    private fun phoneSnippets() {
        val mine = Store.items.filter { !it.fk }.sortedBy { it.abbr.lowercase() }
        if (mine.isEmpty()) {
            Toast.makeText(this, "Nothing added on this phone yet.", Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this).setTitle("Added on this phone")
            .setItems(mine.map { it.abbr.ifBlank { "(no name)" } }.toTypedArray()) { _, i -> edit(mine[i]) }
            .setNegativeButton("Close", null).show()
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
        }
        refresh()
    }
}
