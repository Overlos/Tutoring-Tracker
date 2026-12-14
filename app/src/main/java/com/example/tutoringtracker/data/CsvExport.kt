package com.example.tutoringtracker.data

import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/**
 * The income of one year as a spreadsheet file. Where the comma is the decimal mark (Italy), columns are
 * separated by semicolons, which is what Excel expects there.
 *
 * @param headers titles of the date, student, description and amount columns
 */
fun buildIncomeCsv(
    payments: List<PaymentLog>,
    names: Map<Long, String>,
    year: Int,
    headers: List<String>,
    totalLabel: String,
    locale: Locale = Locale.getDefault()
): String {
    val decimal = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    val separator = if (decimal == ',') ";" else ","

    // A text starting with = + - or @ would be run as a formula by spreadsheet programs.
    fun text(value: String): String {
        val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        return if (safe.contains(separator) || safe.contains('"') || safe.contains('\n') || safe.contains('\r')) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else safe
    }

    fun money(value: Double) = String.format(Locale.ROOT, "%.2f", value).replace('.', decimal)

    val ofYear = payments.filter { LocalDate.ofEpochDay(it.epochDay).year == year }
        .sortedWith(compareBy<PaymentLog> { it.epochDay }.thenBy { it.id })
    // The mark at the start makes Excel read accented letters correctly.
    val out = StringBuilder("﻿")
    out.append(headers.joinToString(separator) { text(it) }).append("\r\n")
    ofYear.forEach {
        val name = it.studentName.ifBlank { names[it.studentId] ?: "?" }
        out.append(
            listOf(LocalDate.ofEpochDay(it.epochDay).toString(), text(name), text(it.description), money(it.amount))
                .joinToString(separator)
        ).append("\r\n")
    }
    out.append(listOf(text(totalLabel), "", "", money(round2(ofYear.sumOf { it.amount }))).joinToString(separator))
        .append("\r\n")
    return out.toString()
}
