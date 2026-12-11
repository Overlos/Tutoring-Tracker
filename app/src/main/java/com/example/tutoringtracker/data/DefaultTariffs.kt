package com.example.tutoringtracker.data

import android.content.Context
import com.example.tutoringtracker.R

/**
 * The four standard tariffs every installation must have:
 *  - Standard  15.00 EUR/h
 *  - Reduced   12.50 EUR/h
 *  - Package Standard 60 EUR for 4 lessons (15 EUR per lesson)
 *  - Package Reduced  50 EUR for 4 lessons (12.50 EUR per lesson)
 *
 * Used when the database is created, after "Clear all data", and by the 8 -> 9 migration.
 */
object DefaultTariffs {
    fun build(context: Context): List<Tariff> = listOf(
        Tariff(
            name = context.getString(R.string.tariff_standard),
            amount = 15.0,
            type = RateType.PER_HOUR,
            packageLessons = 4,
        ),
        Tariff(
            name = context.getString(R.string.tariff_reduced),
            amount = 12.5, type = RateType.PER_HOUR, packageLessons = 4
        ),
        Tariff(
            name = context.getString(R.string.tariff_package_standard),
            amount = 60.0, type = RateType.PACKAGE, packageLessons = 4
        ),
        Tariff(
            name = context.getString(R.string.tariff_package_reduced),
            amount = 50.0, type = RateType.PACKAGE, packageLessons = 4
        )
    )
}
