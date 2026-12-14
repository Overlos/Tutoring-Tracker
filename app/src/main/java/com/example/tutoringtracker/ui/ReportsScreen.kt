package com.example.tutoringtracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.formatCurrency
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val payments by viewModel.payments.collectAsStateWithLifecycle()
    val students by viewModel.students.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val lessons by viewModel.monthLessons.collectAsStateWithLifecycle()

    // Deleted students keep their name through the snapshot stored with each payment.
    val names = payments.filter { it.studentName.isNotBlank() }.associate { it.studentId to it.studentName } +
        students.associate { it.id to it.name }
    val byMonth = payments.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) }
        .mapValues { e -> e.value.sumOf { it.amount } }
    val last12 = (11 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
    val chartData = last12.map { ym ->
        ym.month.getDisplayName(TextStyle.NARROW, Locale.getDefault()) to (byMonth[ym] ?: 0.0)
    }

    val held = lessons.filter { it.status == LessonStatus.DONE }
    val skipped = lessons.count { it.status == LessonStatus.SKIPPED }
    val hours = held.sumOf { it.durationMinutes } / 60.0
    val monthIncomeByStudent = payments
        .filter { YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) == month }
        .groupBy { it.studentId }
        .mapValues { e -> e.value.sumOf { it.amount } }
        .toList().sortedByDescending { it.second }

    val context = LocalContext.current
    val thisYear = LocalDate.now().year
    // Years that have payments, newest first; the current one is always offered.
    val years = (payments.map { LocalDate.ofEpochDay(it.epochDay).year } + thisYear).distinct().sortedDescending()
    var exportYear by rememberSaveable { mutableStateOf(thisYear) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let {
            viewModel.exportIncome(it, exportYear) { success ->
                val message = if (success) R.string.income_export_ok else R.string.income_export_failed
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reports_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.income_last_12), style = MaterialTheme.typography.titleMedium)
                        BarChart(chartData)
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.income_export_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.income_export_desc), style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            years.forEach { year ->
                                FilterChip(
                                    selected = year == exportYear,
                                    onClick = { exportYear = year },
                                    label = { Text(year.toString()) }
                                )
                            }
                        }
                        OutlinedButton(onClick = { csvLauncher.launch("entrate_$exportYear.csv") }) {
                            Text(stringResource(R.string.income_export_button, exportYear.toString()))
                        }
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.goToMonth(month.minusMonths(1)) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.prev_month))
                    }
                    Text(
                        text = "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge
                    )
                    IconButton(onClick = { viewModel.goToMonth(month.plusMonths(1)) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.next_month))
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.report_held, held.size), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.report_skipped, skipped), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.report_hours, String.format(Locale.getDefault(), "%.1f", hours)), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.report_income, formatCurrency(monthIncomeByStudent.sumOf { it.second })),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
            if (monthIncomeByStudent.isNotEmpty()) {
                item { Text(stringResource(R.string.income_by_student), style = MaterialTheme.typography.titleMedium) }
                items(monthIncomeByStudent.size) { i ->
                    val (studentId, amount) = monthIncomeByStudent[i]
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(names[studentId] ?: "?")
                        Text(formatCurrency(amount), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarChart(data: List<Pair<String, Double>>) {
    val max = (data.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
    val barColor: Color = MaterialTheme.colorScheme.primary
    val description = data.joinToString(", ") { "${it.first}: ${formatCurrency(it.second)}" }
    Column(modifier = Modifier.semantics { contentDescription = description }) {
        Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / data.size
            data.forEachIndexed { i, (_, value) ->
                val h = (value / max).toFloat() * size.height
                drawRect(
                    color = barColor,
                    topLeft = Offset(i * slot + slot * 0.15f, size.height - h),
                    size = Size(slot * 0.7f, h)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            data.forEach { (label, _) ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
