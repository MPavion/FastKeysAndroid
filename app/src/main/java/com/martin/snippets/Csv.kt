package com.martin.snippets

/** Minimal RFC 4180 CSV reader/writer (quoted fields, escaped quotes, multi-line cells). */
object Csv {
    fun parse(input: String): List<List<String>> {
        val text = input.removePrefix("﻿")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> { row.add(sb.toString()); sb.clear() }
                    '\r' -> {}
                    '\n' -> {
                        row.add(sb.toString()); sb.clear()
                        rows.add(row); row = mutableListOf()
                    }
                    else -> sb.append(c)
                }
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) {
            row.add(sb.toString())
            rows.add(row)
        }
        return rows
    }

    fun write(rows: List<List<String>>): String =
        rows.joinToString("\r\n") { r -> r.joinToString(",") { quote(it) } } + "\r\n"

    private fun quote(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + s.replace("\"", "\"\"") + "\""
        else s
}
