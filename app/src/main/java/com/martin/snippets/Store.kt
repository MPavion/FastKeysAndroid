package com.martin.snippets

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

data class Snippet(var abbr: String, var text: String, var group: String = "")

/**
 * Snippets live in a local snippets.csv. If a sync folder is chosen (any folder kept in sync by
 * Syncthing, Google Drive, Dropbox, etc.), the same file is mirrored there: newer file wins on
 * load, and every save pushes the local copy out.
 */
object Store {
    const val FILE = "snippets.csv"
    val items = mutableListOf<Snippet>()

    private fun prefs(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private fun local(c: Context) = File(c.filesDir, FILE)

    /** 0 = top left, 1 = top right, 2 = bottom left, 3 = bottom right */
    fun corner(c: Context): Int = prefs(c).getInt("corner", 1)
    fun setCorner(c: Context, v: Int) = prefs(c).edit().putInt("corner", v).apply()
    fun syncUri(c: Context): String? = prefs(c).getString("sync_uri", null)
    fun setSyncUri(c: Context, v: String?) = prefs(c).edit().putString("sync_uri", v).apply()

    fun toCsv(): String = Csv.write(
        listOf(listOf("abbreviation", "expansion", "group")) +
            items.map { listOf(it.abbr, it.text, it.group) }
    )

    fun parseCsv(text: String): List<Snippet> {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return emptyList()
        val first = rows[0].map { it.trim().lowercase() }
        val hasHeader = first.contains("abbreviation") || first.contains("expansion")
        val body = if (hasHeader) rows.drop(1) else rows
        return body
            .filter { it.size >= 2 && (it[0].isNotBlank() || it[1].isNotBlank()) }
            .map { Snippet(it[0], it[1], it.getOrElse(2) { "" }) }
    }

    fun load(c: Context) {
        runCatching { pull(c) }
        items.clear()
        val f = local(c)
        if (f.exists()) items.addAll(parseCsv(f.readText()))
    }

    fun save(c: Context) {
        local(c).writeText(toCsv())
        runCatching { push(c) }
    }

    /** Merge by abbreviation (same abbreviation is overwritten). Returns number of rows read. */
    fun importCsv(c: Context, text: String): Int {
        val incoming = parseCsv(text)
        for (n in incoming) {
            val ex = items.find { it.abbr == n.abbr }
            if (ex != null) {
                ex.text = n.text; ex.group = n.group
            } else items.add(n)
        }
        save(c)
        return incoming.size
    }

    private fun tree(c: Context): DocumentFile? =
        syncUri(c)?.let { DocumentFile.fromTreeUri(c, Uri.parse(it)) }

    private fun pull(c: Context) {
        val t = tree(c) ?: return
        val remote = t.findFile(FILE) ?: return
        val l = local(c)
        if (!l.exists() || remote.lastModified() > l.lastModified()) {
            c.contentResolver.openInputStream(remote.uri)?.use {
                l.writeText(it.readBytes().toString(Charsets.UTF_8))
            }
            if (remote.lastModified() > 0) l.setLastModified(remote.lastModified())
        }
    }

    private fun push(c: Context) {
        val t = tree(c) ?: return
        val remote = t.findFile(FILE) ?: t.createFile("text/csv", FILE) ?: return
        c.contentResolver.openOutputStream(remote.uri, "wt")?.use {
            it.write(local(c).readBytes())
        }
        if (remote.lastModified() > 0) local(c).setLastModified(remote.lastModified())
    }
}
