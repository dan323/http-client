package com.dan323.httpclient.core.application

import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.abs

/**
 * Formats dates with the Day.js tokens the VS Code REST Client uses in `{{$datetime "..."}}`
 * (`YYYY-MM-DD`, not Java's `yyyy-MM-dd`). Names are always English.
 *
 * Text in `[brackets]` is literal, and so is everything that is not a letter, plus `T`. Any other letter is an
 * error: Day.js would copy it, so a pattern in another notation would silently send a wrong date.
 */
internal object DateTimePattern {
    private val TOKEN = Regex("""\[([^\]]+)]|YYYY|YY|M{1,4}|D{1,2}|d{1,4}|H{1,2}|h{1,2}|a|A|m{1,2}|s{1,2}|SSS|Z{1,2}|[A-Za-z]""")

    /** [date] written as [pattern]; throws [IllegalArgumentException] with the reason if a letter has no meaning. */
    fun format(date: ZonedDateTime, pattern: String): String = TOKEN.replace(pattern) { m ->
        if (m.value.startsWith("[")) m.groupValues[1] else dateToken(date, m.value) ?: timeToken(date, m.value) ?: literal(m.value)
    }

    private fun dateToken(date: ZonedDateTime, token: String): String? = when (token) {
        "YY" -> pad(date.year % 100, 2)
        "YYYY" -> pad(date.year, 4)
        "M" -> date.monthValue.toString()
        "MM" -> pad(date.monthValue, 2)
        "MMM" -> english(date.month.name).take(3)
        "MMMM" -> english(date.month.name)
        "D" -> date.dayOfMonth.toString()
        "DD" -> pad(date.dayOfMonth, 2)
        "d" -> (date.dayOfWeek.value % 7).toString() // Sunday is 0
        "dd" -> english(date.dayOfWeek.name).take(2)
        "ddd" -> english(date.dayOfWeek.name).take(3)
        "dddd" -> english(date.dayOfWeek.name)
        else -> null
    }

    private fun timeToken(date: ZonedDateTime, token: String): String? = when (token) {
        "H" -> date.hour.toString()
        "HH" -> pad(date.hour, 2)
        "h" -> hour12(date).toString()
        "hh" -> pad(hour12(date), 2)
        "a" -> if (date.hour < 12) "am" else "pm"
        "A" -> if (date.hour < 12) "AM" else "PM"
        "m" -> date.minute.toString()
        "mm" -> pad(date.minute, 2)
        "s" -> date.second.toString()
        "ss" -> pad(date.second, 2)
        "SSS" -> pad(date.nano / 1_000_000, 3)
        "Z" -> offset(date, ":")
        "ZZ" -> offset(date, "")
        else -> null
    }

    private fun literal(letter: String): String {
        if (letter == "T") return letter
        throw IllegalArgumentException("'$letter' has no meaning in a date format; put literal text in [brackets]")
    }

    private fun hour12(date: ZonedDateTime): Int = (date.hour % 12).let { if (it == 0) 12 else it }

    private fun offset(date: ZonedDateTime, separator: String): String {
        val minutes = date.offset.totalSeconds / 60
        return (if (minutes < 0) "-" else "+") + pad(abs(minutes) / 60, 2) + separator + pad(abs(minutes) % 60, 2)
    }

    private fun english(name: String): String = name.take(1) + name.drop(1).lowercase(Locale.ROOT)

    private fun pad(value: Int, width: Int): String = value.toString().padStart(width, '0')
}
