package com.martin.snippets

import android.content.ClipboardManager
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Dynamic tokens inside snippet text, resolved at the moment of insertion:
 * {date} {date+7} {date-1} {time} {day} {datetime} {clipboard} {cursor}.
 * {cursor} marks where the caret lands afterwards. Dates are UK style (dd/MM/yyyy).
 */
object Tokens {
    private val re = Regex("\\{(datetime|date|time|day|clipboard|cursor)([+-]\\d{1,4})?\\}", RegexOption.IGNORE_CASE)

    /** Returns the resolved text and the caret offset inside it (-1 = end). */
    fun resolve(c: Context, t: String): Pair<String, Int> {
        if (!re.containsMatchIn(t)) return t to -1
        val now = Calendar.getInstance()
        val sb = StringBuilder()
        var last = 0
        var cursor = -1
        for (m in re.findAll(t)) {
            sb.append(t, last, m.range.first)
            val off = m.groupValues[2].toIntOrNull() ?: 0
            fun fmt(p: String): String {
                val cal = now.clone() as Calendar
                cal.add(Calendar.DAY_OF_YEAR, off)
                return SimpleDateFormat(p, Locale.UK).format(cal.time)
            }
            when (m.groupValues[1].lowercase()) {
                "cursor" -> if (cursor < 0) cursor = sb.length
                "clipboard" -> sb.append(clip(c))
                "date" -> sb.append(fmt("dd/MM/yyyy"))
                "day" -> sb.append(fmt("EEEE"))
                "datetime" -> sb.append(fmt("dd/MM/yyyy HH:mm"))
                "time" -> sb.append(SimpleDateFormat("HH:mm", Locale.UK).format(now.time))
            }
            last = m.range.last + 1
        }
        sb.append(t, last, t.length)
        return sb.toString() to cursor
    }

    /** Android may refuse background clipboard reads; an empty string is used then. */
    private fun clip(c: Context): String = runCatching {
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString() ?: ""
    }.getOrDefault("")
}
