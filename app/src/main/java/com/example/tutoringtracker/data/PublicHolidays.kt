package com.example.tutoringtracker.data

import java.time.LocalDate

/** Italian national public holidays. Local patron saint days are not included. */
fun isItalianPublicHoliday(day: Long): Boolean {
    val date = LocalDate.ofEpochDay(day)
    val fixed = when (date.monthValue) {
        1 -> date.dayOfMonth == 1 || date.dayOfMonth == 6
        4 -> date.dayOfMonth == 25
        5 -> date.dayOfMonth == 1
        6 -> date.dayOfMonth == 2
        8 -> date.dayOfMonth == 15
        // Saint Francis is a national holiday again from 2026.
        10 -> date.dayOfMonth == 4 && date.year >= 2026
        11 -> date.dayOfMonth == 1
        12 -> date.dayOfMonth == 8 || date.dayOfMonth == 25 || date.dayOfMonth == 26
        else -> false
    }
    if (fixed) return true
    val easter = easterSunday(date.year)
    return date == easter || date == easter.plusDays(1)
}

/** Gregorian Easter (the "anonymous" algorithm). */
fun easterSunday(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val d = b / 4
    val e = b % 4
    val f = (b + 8) / 25
    val g = (b - f + 1) / 3
    val h = (19 * a + b - d - g + 15) % 30
    val i = c / 4
    val k = c % 4
    val l = (32 + 2 * e + 2 * i - h - k) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val month = (h + l - 7 * m + 114) / 31
    val day = (h + l - 7 * m + 114) % 31 + 1
    return LocalDate.of(year, month, day)
}
