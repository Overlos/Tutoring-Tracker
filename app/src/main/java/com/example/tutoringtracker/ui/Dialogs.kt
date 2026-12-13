package com.example.tutoringtracker.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.ScopeBalance
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.formatCredits
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** How many package credits a lesson uses. */
@Composable
fun CreditsChooser(credits: Double, onChange: (Double) -> Unit) {
    Column {
        Text(text = stringResource(R.string.lesson_credits), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.5, 1.0, 1.5, 2.0).forEach { value ->
                FilterChip(selected = credits == value, onClick = { onChange(value) }, label = { Text(formatCredits(value)) })
            }
        }
    }
}

/** The first other lesson that shares some time with the given slot of a day, or null. */
fun overlappingLesson(lessons: List<Lesson>, day: Long, start: Int, duration: Int, exceptId: Long = 0L): Lesson? =
    lessons.firstOrNull {
        it.id != exceptId && it.epochDay == day && it.status != LessonStatus.SKIPPED &&
            it.startMinutes < start + duration && start < it.startMinutes + it.durationMinutes
    }

/** Asks for a day and a time (moving a lesson, booking a make-up). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimeDialog(
    title: String,
    initialDay: Long,
    initialMinutes: Int,
    warning: (Long, Int) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (Long, Int) -> Unit
) {
    val context = LocalContext.current
    var day by remember { mutableStateOf(initialDay) }
    var minutes by remember { mutableStateOf(initialMinutes) }
    var pickDay by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickDay = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(formatDateLabel(day))
                }
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(context, { _, h, m -> minutes = h * 60 + m }, minutes / 60, minutes % 60, true).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(formatTime(minutes)) }
                warning(day, minutes)?.let { Text(text = it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(day, minutes) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )

    if (pickDay) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickDay = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    pickDay = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickDay = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(state = state) }
    }
}

/** Money handed over: it settles the oldest things owed, the rest stays as credit. */
@Composable
fun ReceivePaymentDialog(
    students: List<Student>,
    balances: List<ScopeBalance>,
    onDismiss: () -> Unit,
    onConfirm: (Long, Double, String) -> Unit
) {
    fun dueOf(student: Student?): Double {
        if (student == null) return 0.0
        val key = student.familyId?.let { "f$it" } ?: "s${student.id}"
        return balances.firstOrNull { it.key == key }?.net ?: 0.0
    }
    // Start on someone who owes money.
    var studentId by remember { mutableStateOf((students.firstOrNull { dueOf(it) > 0.0 } ?: students.firstOrNull())?.id) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val student = students.firstOrNull { it.id == studentId }
    val amount = amountText.replace(',', '.').toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.receive_payment)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(student?.name ?: stringResource(R.string.select_student))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        students.forEach { s ->
                            DropdownMenuItem(text = { Text(s.name) }, onClick = { studentId = s.id; menu = false })
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.receive_payment_hint, formatCurrency(dueOf(student))),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.amount_eur)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.advance_note_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = student != null && amount != null && amount > 0,
                onClick = { onConfirm(student!!.id, amount!!, note.trim()) }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
