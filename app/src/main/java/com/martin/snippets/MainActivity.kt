package com.martin.snippets

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var syncInfo: TextView
    private lateinit var list: LinearLayout
    private lateinit var typingBtn: Button
    private lateinit var autoBtn: Button
    private lateinit var modeBtn: Button
    private lateinit var sideBtn: Button
    private lateinit var cornerPanelBtn: Button

    private val reqImport = 1
    private val reqExport = 2
    private val reqTree = 3

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(16), px(16), px(16))
        }
        status = TextView(this).apply { textSize = 15f }
        syncInfo = TextView(this).apply { setTextColor(Color.GRAY) }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        box.addView(status)
        box.addView(btn("Enable service (Accessibility settings)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        modeBtn = btn("") { pickMode() }
        sideBtn = btn("") { pickSide() }
        cornerPanelBtn = btn("") { Store.setCornerFull(this, !Store.cornerFull(this)); refresh() }
        box.addView(modeBtn)
        box.addView(btn("Swipe corner…") { pickCorner() })
        box.addView(sideBtn)
        box.addView(cornerPanelBtn)
        box.addView(btn("Add snippet") { edit(null) })
        box.addView(btn("Remove prefix from all triggers…") { stripPrefix() })
        box.addView(btn("Import CSV") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                }, reqImport
            )
        })
        box.addView(btn("Export CSV") {
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/csv"
                    putExtra(Intent.EXTRA_TITLE, Store.FILE)
                }, reqExport
            )
        })
        box.addView(btn("Choose sync folder") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }, reqTree)
        })
        typingBtn = btn("") { Store.setTyping(this, !Store.typing(this)); refresh() }
        autoBtn = btn("") { Store.setAutoExpand(this, !Store.autoExpand(this)); refresh() }
        box.addView(typingBtn)
        box.addView(autoBtn)
        box.addView(syncInfo)
        box.addView(TextView(this).apply {
            text = "Snippets"
            textSize = 18f
            setPadding(0, px(16), 0, px(4))
        })
        box.addView(list)
        setContentView(ScrollView(this).apply { addView(box) })
    }

    override fun onResume() {
        super.onResume()
        Store.load(this)
        refresh()
    }

    private fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun serviceEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return s?.contains(packageName) == true
    }

    private fun refresh() {
        val names = arrayOf("top left", "top right", "bottom left", "bottom right")
        status.text = (if (serviceEnabled()) "Service is ON." else "Service is OFF.") +
            " Swipe in from the ${names[Store.corner(this)]} corner or the edge tab while a text field is focused."
        val modes = arrayOf("corner only", "edge tab only", "corner + edge tab")
        modeBtn.text = "Swipe triggers: " + modes[Store.triggerMode(this)]
        sideBtn.text = "Edge tab side: " + if (Store.edgeSide(this) == 1) "right" else "left"
        cornerPanelBtn.text = "Corner swipe opens: " + if (Store.cornerFull(this)) "full-screen search" else "compact list"
        typingBtn.text = "Typed-trigger suggestions: " + if (Store.typing(this)) "ON" else "OFF"
        autoBtn.text = "Auto-expand single triggers on space: " + if (Store.autoExpand(this)) "ON" else "OFF"
        syncInfo.text = Store.syncUri(this)?.let { "Syncing ${Store.FILE} with the chosen folder." }
            ?: "No sync folder chosen (local only)."

        list.removeAllViews()
        if (Store.items.isEmpty()) {
            list.addView(TextView(this).apply { text = "No snippets yet." })
        }
        Store.items.forEach { s ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, px(8), 0, px(8))
                setOnClickListener { edit(s) }
            }
            row.addView(TextView(this).apply {
                text = s.abbr +
                    (if (s.trigger.isBlank()) "" else "  [${s.trigger}]") +
                    (if (s.group.isBlank()) "" else "  ·  ${s.group}")
                textSize = 16f
                setTextColor(Color.BLACK)
            })
            row.addView(TextView(this).apply {
                text = s.text.replace("\n", " ")
                maxLines = 2
                setTextColor(Color.GRAY)
            })
            list.addView(row)
        }
    }

    private fun stripPrefix() {
        val et = EditText(this).apply { setText("z"); setSingleLine() }
        val box = LinearLayout(this).apply {
            setPadding(px(20), px(8), px(20), 0)
            addView(et, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("Remove prefix from triggers")
            .setMessage(
                "Removes this prefix from the start of every trigger, so zmob becomes mob. " +
                    "Short results such as \"car\" or \"pin\" will then react whenever you type them. " +
                    "Turn off auto-expand if that gets in the way."
            )
            .setView(box)
            .setPositiveButton("Remove") { _, _ ->
                val p = et.text.toString().trim().lowercase()
                if (p.isEmpty()) return@setPositiveButton
                var n = 0
                Store.items.forEach { s ->
                    if (s.trigger.length > p.length && s.trigger.lowercase().startsWith(p)) {
                        s.trigger = s.trigger.substring(p.length)
                        n++
                    }
                }
                Store.save(this)
                refresh()
                Toast.makeText(this, "Updated $n triggers", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickMode() {
        AlertDialog.Builder(this)
            .setTitle("Swipe triggers")
            .setItems(arrayOf("Corner only", "Edge tab only (full-screen search)", "Both")) { _, i ->
                Store.setTriggerMode(this, i); refresh()
            }.show()
    }

    private fun pickSide() {
        AlertDialog.Builder(this)
            .setTitle("Edge tab side")
            .setItems(arrayOf("Left", "Right")) { _, i ->
                Store.setEdgeSide(this, i); refresh()
            }.show()
    }

    private fun pickCorner() {
        AlertDialog.Builder(this)
            .setTitle("Swipe in from")
            .setItems(arrayOf("Top left", "Top right", "Bottom left", "Bottom right")) { _, i ->
                Store.setCorner(this, i); refresh()
            }.show()
    }

    private fun edit(s: Snippet?) {
        val ab = EditText(this).apply { hint = "Abbreviation / name"; setText(s?.abbr ?: "") }
        val gr = EditText(this).apply { hint = "Group (optional)"; setText(s?.group ?: "") }
        val tr = EditText(this).apply {
            hint = "Trigger to type (optional; same trigger on several snippets = numbered choices)"
            setText(s?.trigger ?: "")
        }
        val tx = EditText(this).apply {
            hint = "Text to insert"
            minLines = 4
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(s?.text ?: "")
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(ab); addView(gr); addView(tr); addView(tx)
        }
        AlertDialog.Builder(this)
            .setTitle(if (s == null) "New snippet" else "Edit snippet")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val a = ab.text.toString().trim()
                val t = tx.text.toString()
                if (a.isEmpty() && t.isEmpty()) return@setPositiveButton
                if (s == null) Store.items.add(Snippet(a, t, gr.text.toString().trim(), tr.text.toString().trim()))
                else { s.abbr = a; s.text = t; s.group = gr.text.toString().trim(); s.trigger = tr.text.toString().trim() }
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
            reqExport -> {
                contentResolver.openOutputStream(uri, "wt")?.use {
                    it.write(Store.toCsv().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Exported ${Store.items.size} snippets", Toast.LENGTH_SHORT).show()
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
