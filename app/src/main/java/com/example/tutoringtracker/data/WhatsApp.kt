package com.example.tutoringtracker.data

import java.util.Locale

/**
 * The phone number as wa.me wants it: digits only, with the country code. A number typed without one gets
 * the Italian code when the device is set to Italy or Italian.
 */
fun whatsappNumber(phone: String, locale: Locale = Locale.getDefault()): String {
    val trimmed = phone.trim()
    val digits = trimmed.filter(Char::isDigit)
    return when {
        digits.isEmpty() -> ""
        trimmed.startsWith("+") -> digits
        digits.startsWith("00") -> digits.drop(2)
        // Already includes the code: Italian numbers with it are at least 11 digits long.
        digits.startsWith("39") && digits.length >= 11 -> digits
        locale.country == "IT" || locale.language == "it" -> "39$digits"
        else -> digits
    }
}
