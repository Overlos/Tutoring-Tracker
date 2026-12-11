package com.example.tutoringtracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.formatCurrency

/** "Standard · 15.00 €/h" or "Package Standard · 60.00 € (4-lesson package)". */
@Composable
fun Tariff.getLabel(): String {
    val suffix = when (type) {
        RateType.PER_HOUR -> stringResource(R.string.suffix_hour)
        RateType.PER_LESSON -> stringResource(R.string.suffix_lesson)
        RateType.PACKAGE -> " " + stringResource(R.string.suffix_package, packageLessons)
    }
    return "$name · ${formatCurrency(amount)}$suffix"
}
