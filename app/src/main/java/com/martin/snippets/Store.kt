package com.martin.snippets

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** [auto]: expand as soon as the trigger is typed and followed by a space or punctuation (autocorrect style). */
data class Snippet(
    var abbr: String, var text: String, var group: String = "", var trigger: String = "",
    var auto: Boolean = false
)

/**
 * Snippets live in a local snippets.csv. If a sync folder is chosen (any folder kept in sync by
 * Syncthing, Google Drive, Dropbox, etc.), the same file is mirrored there: newer file wins on
 * load, and every save pushes the local copy out.
 */
object Store {
    const val FILE = "snippets.csv"
    val items = mutableListOf<Snippet>()

    private var stamp = -1L
    private var lastPull = 0L
    private var index: Map<String, List<Snippet>> = emptyMap()
    private var maxTrigger = 0

    private fun prefs(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private fun local(c: Context) = File(c.filesDir, FILE)

    /** 0 = top left, 1 = top right, 2 = bottom left, 3 = bottom right */
    fun corner(c: Context): Int = prefs(c).getInt("corner", 1)
    fun setCorner(c: Context, v: Int) = prefs(c).edit().putInt("corner", v).apply()
    /** Which swipe triggers are shown: 0 = corner only, 1 = edge tab only, 2 = both. */
    fun triggerMode(c: Context): Int = prefs(c).getInt("trigger_mode", 2)
    fun setTriggerMode(c: Context, v: Int) = prefs(c).edit().putInt("trigger_mode", v).apply()
    /** Side of the edge tab: 0 = left, 1 = right. */
    fun edgeSide(c: Context): Int = prefs(c).getInt("edge_side", 1)
    fun setEdgeSide(c: Context, v: Int) = prefs(c).edit().putInt("edge_side", v).apply()
    /** Saved vertical position (px from top) of the edge tab; -1 = default. */
    fun edgeY(c: Context): Int = prefs(c).getInt("edge_y", -1)
    fun setEdgeY(c: Context, v: Int) = prefs(c).edit().putInt("edge_y", v).apply()
    /** What the corner swipe opens: false = compact list, true = full-screen search. */
    fun cornerFull(c: Context): Boolean = prefs(c).getBoolean("corner_full", false)
    fun setCornerFull(c: Context, v: Boolean) = prefs(c).edit().putBoolean("corner_full", v).apply()

    fun syncUri(c: Context): String? = prefs(c).getString("sync_uri", null)
    fun setSyncUri(c: Context, v: String?) = prefs(c).edit().putString("sync_uri", v).apply()

    /** Typed-trigger suggestions on/off, and auto-expand of single-variant triggers on space. */
    fun typing(c: Context): Boolean = prefs(c).getBoolean("typing", true)
    fun setTyping(c: Context, v: Boolean) = prefs(c).edit().putBoolean("typing", v).apply()
    fun autoExpand(c: Context): Boolean = prefs(c).getBoolean("auto_expand", true)
    fun setAutoExpand(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto_expand", v).apply()

    fun toCsv(): String = Csv.write(
        listOf(listOf("abbreviation", "expansion", "group", "trigger", "auto")) +
            items.map { listOf(it.abbr, it.text, it.group, it.trigger, if (it.auto) "1" else "") }
    )

    fun parseCsv(text: String): List<Snippet> {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return emptyList()
        val first = rows[0].map { it.trim().lowercase() }
        val hasHeader = first.contains("abbreviation") || first.contains("expansion")
        val body = if (hasHeader) rows.drop(1) else rows
        return body
            .filter { it.size >= 2 && (it[0].isNotBlank() || it[1].isNotBlank()) }
            .map {
                Snippet(
                    it[0], it[1], it.getOrElse(2) { "" }, it.getOrElse(3) { "" },
                    it.getOrElse(4) { "" }.trim().lowercase() in setOf("1", "yes", "true", "auto")
                )
            }
    }

    fun load(c: Context) {
        runCatching { pull(c) }
        lastPull = System.currentTimeMillis()
        readLocal(c)
    }

    private fun readLocal(c: Context) {
        items.clear()
        val f = local(c)
        if (f.exists()) items.addAll(parseCsv(f.readText()))
        stamp = if (f.exists()) f.lastModified() else 0L
        rebuild()
    }

    /** Cheap check used on every keystroke: re-read only if the file changed. */
    private fun ensureFresh(c: Context) {
        val now = System.currentTimeMillis()
        if (now - lastPull > 30_000) {
            lastPull = now
            runCatching { pull(c) }
        }
        val f = local(c)
        val m = if (f.exists()) f.lastModified() else 0L
        if (m != stamp) readLocal(c)
    }

    private fun rebuild() {
        index = items.filter { it.trigger.isNotBlank() }.groupBy { it.trigger.trim().lowercase() }
        maxTrigger = (index.keys.maxOfOrNull { it.length } ?: 0).coerceAtMost(64)
    }

    /**
     * Longest trigger that [s] ends with, starting on a word boundary.
     * Returns (start index in s, variants in file order), or null.
     */
    fun matchAtEnd(c: Context, s: String): Pair<Int, List<Snippet>>? {
        ensureFresh(c)
        if (index.isEmpty()) return null
        val lower = s.lowercase().let { if (it.length == s.length) it else s }
        for (len in minOf(maxTrigger, lower.length) downTo 1) {
            val start = lower.length - len
            val v = index[lower.substring(start)] ?: continue
            if (start == 0 || !lower[start - 1].isLetterOrDigit()) return start to v
        }
        return null
    }

    fun save(c: Context) {
        local(c).writeText(toCsv())
        runCatching { push(c) }
        stamp = local(c).lastModified()
        rebuild()
    }

    /** Merge by abbreviation (same abbreviation is overwritten). Returns number of rows read. */
    fun importCsv(c: Context, text: String): Int {
        val incoming = parseCsv(text)
        for (n in incoming) {
            val ex = items.find { it.abbr == n.abbr }
            if (ex != null) {
                ex.text = n.text; ex.group = n.group; ex.trigger = n.trigger; ex.auto = n.auto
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
