package com.martin.snippets

/** Reads the Snippets block of a FastKeys settings file (.fdb). Port of tools/convert_fastkeys.py. */
object Fdb {
    private const val SEP = "•"
    private const val NL = "¶"
    private const val RTF = "♥"
    private const val BOX = "▬"
    private const val END = "∟"
    private const val ZWJ = "‍"
    val AUTO = setOf("sigper", "bwm", ":'", ":(", ":)", "runnypoo")

    private val inputRe = Regex("%(INPUT|SELECT)_([^%]*)%")
    private val varRe = Regex("%A_([A-Za-z]+)%")

    private fun clean(t0: String): String {
        var t = if (t0.contains(RTF)) t0.substringAfter(RTF) else t0
        t = t.replace(NL, "\n")
        for (ch in "!#+^") t = t.replace("{$ch}", ch.toString())
        return t.replace("{{}", "{").replace("{}}", "}").replace(' ', ' ')
    }

    private fun placeholders(t0: String): String {
        var t = inputRe.replace(t0) { m ->
            val p = m.groupValues[2].split(BOX)
            val label = (if (p.size > 1 && p[1].isNotBlank()) p[1] else p[0]).trim()
            "[$label]"
        }
        t = varRe.replace(t) { "[${it.groupValues[1]}]" }
        return t.replace("%FirstName%", "[FirstName]")
    }

    private fun alternatives(text: String): List<String> {
        val merged = mutableListOf<String>()
        for (c in text.split("\n/")) {
            if (merged.isNotEmpty() && c.startsWith(ZWJ)) merged[merged.size - 1] += c else merged.add(c)
        }
        return merged.filter { it.isNotBlank() }
    }

    private fun label(name: String, chunk: String, n: Int, total: Int): String {
        if (total == 1) return name
        val first = chunk.trim().lines().firstOrNull() ?: n.toString()
        return "$name: " + if (first.length <= 38) first else first.take(37) + "…"
    }

    fun parse(raw: String): List<Snippet> {
        val lines = raw.removePrefix("﻿").lines().map { it.trimEnd('\r') }
        val blocks = mutableListOf<List<String>>()
        var cur = mutableListOf<String>()
        for (ln in lines) {
            cur.add(ln)
            if (ln.trim() == END) { blocks.add(cur); cur = mutableListOf() }
        }
        if (blocks.size < 3) throw IllegalArgumentException("Not a FastKeys settings file")
        val blk = blocks[2]
        val groups = blk[0].split("|")
        val out = mutableListOf<Snippet>()
        var section = 0
        var entry = 0
        for (line in blk.drop(2)) {
            if (line.trim() == END) break
            if (line.trim() == "→") { section++; continue }
            val p = line.split(SEP)
            if (p.size < 13 || (p[0] != "0" && p[0] != "1")) continue
            val abbr = p[1]; val name0 = p[11]; val typ = p[12]
            if (typ != "Send" || abbr.isEmpty()) continue
            val group = groups.getOrElse(section) { "" }
            val rawText = clean(p[2])
            val text = placeholders(rawText)
            val name = placeholders(name0.replace(' ', ' '))
            val chunks = alternatives(text).map { it.trimEnd('\n') }
            val rawChunks = alternatives(rawText).map { it.trimEnd('\n') }
            entry++
            chunks.forEachIndexed { i, c ->
                val s = Snippet(label(name.ifEmpty { abbr }, c, i + 1, chunks.size), c, group, abbr,
                    abbr in AUTO, false)
                s.fk = true
                s.entry = entry; s.entryName = name0.replace('\u00a0', ' ').ifEmpty { abbr }
                s.native = if (rawChunks.size == chunks.size) rawChunks[i] else null   // keeps %INPUT_..% for export
                if (out.none { it.abbr == s.abbr && it.text == s.text && it.group == s.group && it.trigger == s.trigger }) out.add(s)
            }
        }
        return out
    }
}
