package com.martin.snippets

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** [sensitive]: locked behind the PIN (shown as locked until unlocked; unlock lasts 15 minutes).
 *  [auto]: expand as soon as the trigger is typed and followed by a space or punctuation (autocorrect style). */
data class Snippet(
    var abbr: String, var text: String, var group: String = "", var trigger: String = "",
    var auto: Boolean = false, var sensitive: Boolean = false
) {
    /** Comes from the FastKeys file: read-only here, never written to the CSV. */
    var fk: Boolean = false
    /** Comma-separated app package names this snippet is limited to; blank = every app. */
    var apps: String = ""
    /** FastKeys entry number, its original name, and its text before [Label] conversion (export only). */
    var entry: Int = -1
    var entryName: String = ""
    var native: String? = null
}

/**
 * Snippets live in a local snippets.csv. If a sync folder is chosen (any folder kept in sync by
 * Syncthing, Google Drive, Dropbox, etc.), the same file is mirrored there: newer file wins on
 * load, and every save pushes the local copy out.
 */
object Store {
    const val FILE = "snippets.csv"
    val items = mutableListOf<Snippet>()
    /** Items to show and search: everything except local copies hidden by a FastKeys snippet with the same trigger. */
    fun visible(): List<Snippet> = items.filter { !shadowed(it) }
    /** The app currently in front (set by the service); used for app-specific snippets. */
    @Volatile var appPkg: String = ""
    private fun inApp(s: Snippet): Boolean {
        if (s.apps.isBlank()) return true
        val p = appPkg.lowercase()
        return s.apps.split(',', ';', '\n').any { it.trim().lowercase() == p }
    }
    /** Trigger without its group prefix (contact-phone in group Contact shows as phone). */
    fun shortTrigger(c: Context, s: Snippet): String {
        val t = s.trigger
        if (!prefs(c).getBoolean("hide_prefix", true)) return t
        val i = t.indexOf('-')
        if (i <= 0 || i == t.length - 1) return t
        val g = s.group.trim().lowercase().substringBefore('/')
        val p = t.substring(0, i).lowercase()
        return if (g.isNotEmpty() && (p == g.replace(" ", "") || p == g.substringBefore(' '))) t.substring(i + 1) else t
    }
    fun hidePrefix(c: Context): Boolean = prefs(c).getBoolean("hide_prefix", true)
    fun setHidePrefix(c: Context, v: Boolean) = prefs(c).edit().putBoolean("hide_prefix", v).apply()

    /** Visible items that apply in the current app, pinned and most-used first. */
    fun active(): List<Snippet> = visible().filter { inApp(it) }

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
    /** Size of the edge tab: 0 = small, 1 = medium (the original size), 2 = large. */
    fun edgeSize(c: Context): Int = prefs(c).getInt("edge_size", 1)
    fun setEdgeSize(c: Context, v: Int) = prefs(c).edit().putInt("edge_size", v).apply()
    /** Saved vertical position (px from top) of the edge tab; -1 = default. */
    fun edgeY(c: Context): Int = prefs(c).getInt("edge_y", -1)
    fun setEdgeY(c: Context, v: Int) = prefs(c).edit().putInt("edge_y", v).apply()
    /** What the corner swipe opens: false = compact list, true = full-screen search. */
    fun cornerFull(c: Context): Boolean = prefs(c).getBoolean("corner_full", false)
    fun setCornerFull(c: Context, v: Boolean) = prefs(c).edit().putBoolean("corner_full", v).apply()

    fun syncUri(c: Context): String? = prefs(c).getString("sync_uri", null)
    fun setSyncUri(c: Context, v: String?) = prefs(c).edit().putString("sync_uri", v).apply()

    /** The live FastKeys settings file (.fdb), chosen once. Re-read only when its modified time changes. */
    fun fdbUri(c: Context): String? = prefs(c).getString("fdb_uri", null)
    fun setFdbUri(c: Context, v: String?) {
        prefs(c).edit().putString("fdb_uri", v).putLong("fdb_stamp", -1L).apply()
        if (v == null) { fdbItems = emptyList(); fdbCache(c).delete() }
    }
    fun fdbCount(): Int = fdbItems.size
    private var fdbItems: List<Snippet> = emptyList()
    private var fdbLoaded = false
    private fun fdbCache(c: Context) = File(c.filesDir, "fastkeys-cache.fdb")

    /** Returns true if the item list changed. Reads the file only if its modified time differs from last import. */
    private fun refreshFdb(c: Context): Boolean {
        val u = fdbUri(c) ?: return if (fdbItems.isNotEmpty()) { fdbItems = emptyList(); true } else false
        var changed = false
        runCatching {
            val d = DocumentFile.fromSingleUri(c, Uri.parse(u))
            val lm = d?.lastModified() ?: 0L
            if (d != null && d.exists() && (lm != prefs(c).getLong("fdb_stamp", -1L) || !fdbCache(c).exists())) {
                val txt = c.contentResolver.openInputStream(d.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                if (txt != null) {
                    val parsed = Fdb.parse(txt)           // throws if not a FastKeys file: cache untouched
                    fdbCache(c).writeText(txt)
                    prefs(c).edit().putLong("fdb_stamp", lm).apply()
                    fdbItems = parsed; fdbLoaded = true; changed = true
                }
            }
        }
        if (!fdbLoaded) {   // first run after launch: use the cached copy if reading failed or nothing changed
            runCatching { if (fdbCache(c).exists()) { fdbItems = Fdb.parse(fdbCache(c).readText()); changed = true } }
            fdbLoaded = true
        }
        return changed
    }

    /** Local item hidden because FastKeys defines the same trigger. */
    fun shadowed(s: Snippet): Boolean = !s.fk && s.trigger.isNotBlank() && fdbTriggers.contains(s.trigger.trim().lowercase())
    private var fdbTriggers: Set<String> = emptySet()

    /** Typed-trigger suggestions on/off, and auto-expand of single-variant triggers on space. */
    /** Vibration cues when the picker opens and when the tab or square is moved. */
    fun haptics(c: Context): Boolean = prefs(c).getBoolean("haptics", true)
    fun setHaptics(c: Context, v: Boolean) = prefs(c).edit().putBoolean("haptics", v).apply()

    fun typing(c: Context): Boolean = prefs(c).getBoolean("typing", true)
    fun setTyping(c: Context, v: Boolean) = prefs(c).edit().putBoolean("typing", v).apply()
    fun autoExpand(c: Context): Boolean = prefs(c).getBoolean("auto_expand", true)
    fun setAutoExpand(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto_expand", v).apply()

    // ---- what gets locked: per-snippet flag, trigger prefixes, or whole groups (comma-separated lists) ----
    private var lockPrefixes: List<String> = emptyList()
    private var lockGroups: List<String> = emptyList()
    private fun splitList(v: String) = v.split(',', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    fun lockPrefixText(c: Context): String = prefs(c).getString("lock_prefixes", "")!!
    fun lockGroupText(c: Context): String = prefs(c).getString("lock_groups", "")!!
    fun setLockRules(c: Context, prefixes: String, groups: String) {
        prefs(c).edit().putString("lock_prefixes", prefixes).putString("lock_groups", groups).apply()
        loadRules(c)
    }
    private fun loadRules(c: Context) {
        // v0.5 installs that already had a PIN used built-in prefixes; keep those locked until the user changes the rules.
        if (!prefs(c).contains("lock_prefixes") && hasPin(c))
            prefs(c).edit().putString("lock_prefixes", "coding-api, personal-").apply()
        lockPrefixes = splitList(lockPrefixText(c)); lockGroups = splitList(lockGroupText(c))
    }
    fun isLocked(s: Snippet): Boolean =
        s.sensitive || lockPrefixes.any { s.trigger.lowercase().startsWith(it) } ||
            (s.group.isNotBlank() && s.group.trim().lowercase() in lockGroups)

    // ---- apps to skip: nothing is shown or read in these ----
    fun skipped(c: Context): Set<String> = prefs(c).getStringSet("skip_apps", emptySet()) ?: emptySet()
    fun setSkipped(c: Context, v: Set<String>) { prefs(c).edit().putStringSet("skip_apps", v).apply(); gameCache.clear() }
    fun skipGames(c: Context): Boolean = prefs(c).getBoolean("skip_games", false)
    fun setSkipGames(c: Context, v: Boolean) = prefs(c).edit().putBoolean("skip_games", v).apply()
    private val gameCache = HashMap<String, Boolean>()
    private fun isGame(c: Context, pkg: String): Boolean = gameCache.getOrPut(pkg) {
        runCatching {
            @Suppress("DEPRECATION")
            val i = c.packageManager.getApplicationInfo(pkg, 0)
            i.category == android.content.pm.ApplicationInfo.CATEGORY_GAME ||
                (i.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
        }.getOrDefault(false)
    }
    fun isSkipped(c: Context, pkg: String): Boolean =
        pkg.isNotEmpty() && (pkg in skipped(c) || (skipGames(c) && isGame(c, pkg)))

    // ---- use counts and pins ----
    private fun key(s: Snippet) = (s.trigger + "|" + s.abbr).lowercase()
    fun useCount(c: Context, s: Snippet): Int = prefs(c).getInt("use:" + key(s), 0)
    fun bump(c: Context, s: Snippet) = prefs(c).edit().putInt("use:" + key(s), useCount(c, s) + 1).apply()
    fun isPinned(c: Context, s: Snippet): Boolean = (prefs(c).getStringSet("pins", emptySet()) ?: emptySet()).contains(key(s))
    fun togglePin(c: Context, s: Snippet) {
        val cur = (prefs(c).getStringSet("pins", emptySet()) ?: emptySet()).toMutableSet()
        if (!cur.add(key(s))) cur.remove(key(s))
        prefs(c).edit().putStringSet("pins", cur).apply()
    }
    /** Pinned first, then most used; the sort is stable so ties keep file order. */
    fun ranked(c: Context, l: List<Snippet>): List<Snippet> =
        l.sortedWith(compareByDescending<Snippet> { isPinned(c, it) }.thenByDescending { useCount(c, it) })

    // ---- word suggestions (optional): a chosen .txt word list plus words from unlocked snippets ----
    fun wordsOn(c: Context): Boolean = prefs(c).getBoolean("words_on", false)
    fun setWordsOn(c: Context, v: Boolean) = prefs(c).edit().putBoolean("words_on", v).apply()
    fun wordlistUri(c: Context): String? = prefs(c).getString("wl_uri", null)
    fun setWordlistUri(c: Context, v: String?) {
        prefs(c).edit().putString("wl_uri", v).putLong("wl_stamp", -1L).apply()
        if (v == null) File(c.filesDir, "wordlist.txt").delete()
        wordsDirty = true
    }
    private var fileWords: List<String> = emptyList()
    private var allWords: List<String> = emptyList()
    private var wordsDirty = true
    fun wordCount(): Int = allWords.size

    private fun refreshWordlist(c: Context) {
        val u = wordlistUri(c) ?: return
        runCatching {
            val d = DocumentFile.fromSingleUri(c, Uri.parse(u)) ?: return
            val f = File(c.filesDir, "wordlist.txt")
            val lm = d.lastModified()
            if (d.exists() && (lm != prefs(c).getLong("wl_stamp", -1L) || !f.exists())) {
                c.contentResolver.openInputStream(d.uri)?.use { f.writeText(it.readBytes().toString(Charsets.UTF_8)) }
                prefs(c).edit().putLong("wl_stamp", lm).apply()
                wordsDirty = true
            }
        }
    }

    private fun buildWords(c: Context) {
        val f = File(c.filesDir, "wordlist.txt")
        fileWords = if (wordlistUri(c) != null && f.exists())
            f.readLines().map { it.trim() }.filter { it.length >= 3 && it.all { ch -> ch.isLetter() || ch == '\'' || ch == '-' } }
        else emptyList()
        val fromSnippets = LinkedHashSet<String>()
        for (s in items) {
            if (isLocked(s)) continue   // locked text never feeds suggestions
            Regex("[A-Za-z][A-Za-z'-]{4,}").findAll(s.text).forEach { fromSnippets.add(it.value) }
            if (fromSnippets.size > 5000) break
        }
        allWords = (fileWords + fromSnippets).distinctBy { it.lowercase() }
        wordsDirty = false
    }

    /** Up to [n] words starting with [prefix] (not equal to it), file order = frequency order. */
    fun suggest(c: Context, prefix: String, n: Int = 3): List<String> {
        if (!wordsOn(c) || prefix.length < 3) return emptyList()
        if (wordsDirty) buildWords(c)
        val p = prefix.lowercase()
        return allWords.asSequence().filter { it.lowercase().startsWith(p) && it.length > p.length }.take(n).toList()
    }

    // ---- backup and restore of settings and phone-added snippets (not the PIN, not file locations) ----
    private val NO_BACKUP = setOf("pin_hash", "pin_salt", "sync_uri", "fdb_uri", "fdb_stamp", "wl_uri", "wl_stamp")

    fun backupJson(c: Context): String {
        val o = org.json.JSONObject()
        o.put("app", "FastKeysAndroid"); o.put("version", 1)
        o.put("csv", toCsv())
        val p = org.json.JSONObject()
        for ((k, v) in prefs(c).all) {
            if (k in NO_BACKUP) continue
            when (v) {
                is Set<*> -> p.put(k, org.json.JSONArray(v.map { it.toString() }))
                else -> p.put(k, v)
            }
        }
        o.put("prefs", p)
        return o.toString(2)
    }

    /** Returns false if the text is not one of our backups. */
    fun restoreJson(c: Context, text: String): Boolean {
        val o = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return false
        if (o.optString("app") != "FastKeysAndroid") return false
        val e = prefs(c).edit()
        val p = o.optJSONObject("prefs")
        if (p != null) for (k in p.keys()) {
            if (k in NO_BACKUP) continue
            when (val v = p.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is String -> e.putString(k, v)
                is org.json.JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
            }
        }
        e.apply()
        local(c).writeText(o.optString("csv", ""))
        wordsDirty = true
        load(c)
        save(c)
        return true
    }

    // ---- PIN lock for sensitive snippets: enter once, stays open for 15 minutes ----
    const val UNLOCK_MS = 15 * 60 * 1000L
    @Volatile private var unlockedUntil = 0L
    private var fails = 0
    private var lockoutUntil = 0L

    fun isUnlocked(): Boolean = System.currentTimeMillis() < unlockedUntil
    fun lock() { unlockedUntil = 0L }
    fun hasPin(c: Context): Boolean = prefs(c).getString("pin_hash", null) != null

    private fun hashPin(salt: String, pin: String): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray())
        return android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP)
    }

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            .let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }
        prefs(c).edit().putString("pin_salt", salt).putString("pin_hash", hashPin(salt, pin)).apply()
        lock()
    }

    /** Seconds left of the wrong-PIN lockout, or 0. */
    fun lockoutSeconds(): Int = ((lockoutUntil - System.currentTimeMillis()) / 1000 + 1).toInt().coerceAtLeast(0)
        .let { if (System.currentTimeMillis() < lockoutUntil) it else 0 }

    fun checkPin(c: Context, pin: String): Boolean {
        if (System.currentTimeMillis() < lockoutUntil) return false
        val salt = prefs(c).getString("pin_salt", null) ?: return false
        val want = prefs(c).getString("pin_hash", null) ?: return false
        val ok = java.security.MessageDigest.isEqual(hashPin(salt, pin).toByteArray(), want.toByteArray())
        if (ok) { fails = 0; unlockedUntil = System.currentTimeMillis() + UNLOCK_MS }
        else if (++fails >= 5) { fails = 0; lockoutUntil = System.currentTimeMillis() + 30_000 }
        return ok
    }

    fun toCsv(): String = Csv.write(
        listOf(listOf("abbreviation", "expansion", "group", "trigger", "auto", "sensitive", "apps")) +
            items.filter { !it.fk }.map {
                listOf(it.abbr, it.text, it.group, it.trigger,
                    if (it.auto) "1" else "", if (it.sensitive) "1" else "", it.apps)
            }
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
                    it.getOrElse(4) { "" }.trim().lowercase() in setOf("1", "yes", "true", "auto"),
                    it.getOrElse(5) { "" }.trim().lowercase() in setOf("1", "yes", "true", "locked")
                ).also { n -> n.apps = it.getOrElse(6) { "" }.trim() }
            }
    }

    fun load(c: Context) {
        runCatching { pull(c) }
        lastPull = System.currentTimeMillis()
        loadRules(c)
        refreshFdb(c)
        refreshWordlist(c)
        readLocal(c)
    }

    private fun readLocal(c: Context) {
        items.clear()
        val f = local(c)
        if (f.exists()) items.addAll(parseCsv(f.readText()))
        items.addAll(fdbItems)
        stamp = if (f.exists()) f.lastModified() else 0L
        rebuild()
    }

    /** Cheap check used on every keystroke: re-read only if the file changed. */
    private fun ensureFresh(c: Context) {
        val now = System.currentTimeMillis()
        if (now - lastPull > 30_000) {
            lastPull = now
            runCatching { pull(c) }
            if (refreshFdb(c)) stamp = -1L
            loadRules(c)
            refreshWordlist(c)
        }
        val f = local(c)
        val m = if (f.exists()) f.lastModified() else 0L
        if (m != stamp) readLocal(c)
    }

    private fun rebuild() {
        wordsDirty = true
        fdbTriggers = items.filter { it.fk }.map { it.trigger.trim().lowercase() }.toSet()
        index = items.filter { it.trigger.isNotBlank() && !shadowed(it) }.groupBy { it.trigger.trim().lowercase() }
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
            val v = index[lower.substring(start)]?.filter { inApp(it) }?.takeIf { it.isNotEmpty() } ?: continue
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
            val ex = items.find { !it.fk && it.abbr == n.abbr }
            if (ex != null) {
                ex.text = n.text; ex.group = n.group; ex.trigger = n.trigger; ex.auto = n.auto; ex.sensitive = n.sensitive; ex.apps = n.apps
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
