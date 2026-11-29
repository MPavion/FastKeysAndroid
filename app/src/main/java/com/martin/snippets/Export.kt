package com.martin.snippets

import android.content.Context
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports every group as its own Excel file (no header row; columns: trigger, text, name), all inside one zip.
 * Each file can be imported into FastKeys with Import > Microsoft Excel > New Tab.
 */
object Export {
    private val ph = Regex("\\[([A-Za-z][^\\[\\]\\n]{0,59})\\](?!\\()")

    private class Row(val trigger: String, val text: String, val name: String)

    /** [Label] fields become FastKeys input boxes again. */
    private fun toNative(t: String) = ph.replace(t) {
        val l = it.groupValues[1]
        "%INPUT_" + l.replace(" ", "") + "▬" + l + "▬▬0▬0▬7▬▬0%"
    }

    private fun rows(c: Context, includeLocked: Boolean): Map<String, List<Row>> {
        val out = LinkedHashMap<String, MutableList<Row>>()
        val doneEntries = HashSet<Int>()
        val all = Store.visible()
        for (s in all) {
            if (!includeLocked && Store.isLocked(s)) continue
            if (s.trigger.isBlank()) continue
            val g = s.group.trim().ifEmpty { "Ungrouped" }
            val list = out.getOrPut(g) { mutableListOf() }
            if (s.fk && s.entry >= 0) {
                if (!doneEntries.add(s.entry)) continue   // alternatives of one FastKeys entry go back into one row
                val parts = all.filter { it.fk && it.entry == s.entry }
                list.add(Row(s.trigger, parts.joinToString("\n/") { it.native ?: toNative(it.text) }, s.entryName))
            } else list.add(Row(s.trigger, toNative(s.text), s.abbr))
        }
        return out
    }

    fun lockedCount(): Int = Store.visible().count { Store.isLocked(it) }

    /** Returns the number of snippets written. */
    fun writeZip(c: Context, out: OutputStream, includeLocked: Boolean): Int {
        var n = 0
        val used = HashSet<String>()
        ZipOutputStream(out).use { zip ->
            for ((g, list) in rows(c, includeLocked)) {
                var base = "FastKeys import - " + g.replace(Regex("[\\\\/:*?\"<>|]"), "-").trim()
                while (!used.add(base.lowercase())) base += "_"
                zip.putNextEntry(ZipEntry("$base.xlsx"))
                zip.write(xlsx(g, list))
                zip.closeEntry()
                n += list.size
            }
        }
        return n
    }

    private fun esc(s: String): String {
        val b = StringBuilder()
        for (ch in s) when {
            ch == '&' -> b.append("&amp;")
            ch == '<' -> b.append("&lt;")
            ch == '>' -> b.append("&gt;")
            ch == '\n' -> b.append("&#10;")
            ch == '\t' || ch >= ' ' -> b.append(ch)   // drops other control characters (invalid in XML)
        }
        return b.toString()
    }

    private fun cell(ref: String, v: String) =
        "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v)}</t></is></c>"

    private fun xlsx(group: String, rows: List<Row>): ByteArray {
        val sheet = StringBuilder()
        sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sheet.append("<cols><col min=\"1\" max=\"1\" width=\"30\" customWidth=\"1\"/><col min=\"2\" max=\"2\" width=\"70\" customWidth=\"1\"/><col min=\"3\" max=\"3\" width=\"36\" customWidth=\"1\"/></cols>")
        sheet.append("<sheetData>")
        rows.forEachIndexed { i, r ->
            val n = i + 1
            sheet.append("<row r=\"$n\">").append(cell("A$n", r.trigger)).append(cell("B$n", r.text)).append(cell("C$n", r.name)).append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val title = esc(group.replace(Regex("[\\\\/?*\\[\\]:]"), "-").take(31).ifBlank { "Snippets" })
        val parts = linkedMapOf(
            "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>",
            "_rels/.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"$title\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/worksheets/sheet1.xml" to sheet.toString()
        )
        val bos = java.io.ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, body) in parts) {
                z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}
