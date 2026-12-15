package com.example.tutoringtracker.ui

import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Family
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.canCover
import com.example.tutoringtracker.data.computeAmount
import com.example.tutoringtracker.data.defaultTariffFor
import com.example.tutoringtracker.data.creditsLeft
import com.example.tutoringtracker.data.endDateTime
import com.example.tutoringtracker.data.formatCredits
import com.example.tutoringtracker.data.isItalianPublicHoliday
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import com.example.tutoringtracker.data.remaining
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

enum class CalendarViewMode { MONTH, WEEK, AGENDA }

@Composable
fun CalendarScreen(viewModel: MainViewModel) {
    val month by viewModel.month.collectAsState()
    val selectedDate by viewModel.selectedDay.collectAsState()
    // Includes a week on each side of the month, so the week view works across month boundaries.
    val lessons by viewModel.calendarLessons.collectAsState()
    val students by viewModel.students.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val families by viewModel.families.collectAsState()
    val allLessons by viewModel.allLessons.collectAsState()
    val studentPackages by viewModel.studentPackages.collectAsState()
    val teacherHolidays by viewModel.teacherHolidays.collectAsState()
    val skipPublicHolidays by viewModel.skipPublicHolidays.collectAsState()

    var viewMode by remember { mutableStateOf(CalendarViewMode.MONTH) }
    var showAddLessonDialog by remember { mutableStateOf(false) }

    val studentNames = remember(students) { students.associate { it.id to it.name } }
    val lessonsByDay = remember(lessons) { lessons.groupBy { it.epochDay } }
    val today = LocalDate.now()

    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        // View mode selector (Month / Week / Agenda)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = viewMode == CalendarViewMode.MONTH,
                onClick = { viewMode = CalendarViewMode.MONTH },
                label = { Text(stringResource(R.string.view_month)) }
            )
            Spacer(modifier = Modifier.size(8.dp))
            FilterChip(
                selected = viewMode == CalendarViewMode.WEEK,
                onClick = { viewMode = CalendarViewMode.WEEK },
                label = { Text(stringResource(R.string.view_week)) }
            )
            Spacer(modifier = Modifier.size(8.dp))
            FilterChip(
                selected = viewMode == CalendarViewMode.AGENDA,
                onClick = { viewMode = CalendarViewMode.AGENDA },
                label = { Text(stringResource(R.string.view_agenda)) }
            )
        }

        if (viewMode == CalendarViewMode.MONTH) {
            val offset = month.atDay(1).dayOfWeek.value - 1
            val totalDays = month.lengthOfMonth()
            val rows = (offset + totalDays + 6) / 7

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.goToMonth(month.minusMonths(1)) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.prev_month))
                }
                Text(
                    text = "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { viewModel.goToMonth(month.plusMonths(1)) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.next_month))
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { dayOfWeek ->
                    Text(
                        text = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            for (rowIndex in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (columnIndex in 0..6) {
                        val dayOfMonth = rowIndex * 7 + columnIndex - offset + 1
                        if (dayOfMonth in 1..totalDays) {
                            val date = month.atDay(dayOfMonth)
                            DayCell(
                                dayNumber = dayOfMonth,
                                selected = date == selectedDate,
                                isToday = date == today,
                                lessons = lessonsByDay[date.toEpochDay()].orEmpty(),
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.selectDay(date) }
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f).height(52.dp))
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatDateLabel(selectedDate.toEpochDay()),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedDate != today) {
                    TextButton(onClick = { viewModel.selectDay(today) }) {
                        Text(stringResource(R.string.today))
                    }
                }
            }

            // Why the usual lessons are missing on this day.
            val chosenDay = selectedDate.toEpochDay()
            val closedReason = when {
                teacherHolidays.any { chosenDay in it.startEpochDay..it.endEpochDay } -> R.string.closed_time_off
                skipPublicHolidays && isItalianPublicHoliday(chosenDay) -> R.string.closed_public_holiday
                else -> null
            }
            if (closedReason != null) {
                Text(
                    text = stringResource(closedReason),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val selectedDayLessons = lessonsByDay[selectedDate.toEpochDay()].orEmpty()
            if (selectedDayLessons.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_lessons),
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.outline
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).padding(top = 8.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(selectedDayLessons, key = { it.id }) { lesson ->
                    LessonRow(
                        lesson = lesson,
                        studentName = studentNames[lesson.studentId] ?: "?",
                        showDate = false,
                        onClick = { viewModel.openLessonId.value = lesson.id }
                    )
                }
            }
        } else if (viewMode == CalendarViewMode.AGENDA) {
            val from = today.toEpochDay()
            val upcoming = allLessons
                .filter { it.epochDay >= from && it.epochDay < from + 30 && it.status != LessonStatus.SKIPPED }
                .sortedWith(compareBy<Lesson> { it.epochDay }.thenBy { it.startMinutes })
                .groupBy { it.epochDay }
            Text(
                text = stringResource(R.string.agenda_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            if (upcoming.isEmpty()) {
                Text(text = stringResource(R.string.agenda_empty), color = MaterialTheme.colorScheme.outline)
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                upcoming.forEach { (day, dayLessons) ->
                    item(key = "day$day") {
                        Text(
                            text = formatDateLabel(day),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(dayLessons, key = { it.id }) { lesson ->
                        LessonRow(
                            lesson = lesson,
                            studentName = studentNames[lesson.studentId] ?: "?",
                            showDate = false,
                            onClick = { viewModel.openLessonId.value = lesson.id }
                        )
                    }
                }
            }
        } else {
            // Week View
            val startOfWeek = selectedDate.with(DayOfWeek.MONDAY)
            val endOfWeek = startOfWeek.plusDays(6)

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.selectDay(selectedDate.minusWeeks(1)) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.prev_week))
                }
                Text(
                    text = "${formatDateLabel(startOfWeek.toEpochDay())} – ${formatDateLabel(endOfWeek.toEpochDay())}",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { viewModel.selectDay(selectedDate.plusWeeks(1)) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.next_week))
                }
            }

            if (today < startOfWeek || today > startOfWeek.plusDays(6)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { viewModel.selectDay(today) }) {
                        Text(stringResource(R.string.today))
                    }
                }
            }

            val weekDays = (0..6).map { startOfWeek.plusDays(it.toLong()) }
            LazyColumn(
                modifier = Modifier.weight(1f).padding(top = 4.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(weekDays, key = { it.toEpochDay() }) { day ->
                    val dayLessons = lessonsByDay[day.toEpochDay()].orEmpty()
                    val isToday = day == today
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectDay(day) },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatDateLabel(day.toEpochDay()),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                )
                                if (isToday) {
                                    Text(
                                        text = stringResource(R.string.today),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (dayLessons.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.no_lessons),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            } else {
                                dayLessons.forEach { lesson ->
                                    LessonRow(
                                        lesson = lesson,
                                        studentName = studentNames[lesson.studentId] ?: "?",
                                        showDate = false,
                                        onClick = { viewModel.openLessonId.value = lesson.id }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
        FloatingActionButton(
            onClick = { showAddLessonDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_lesson))
        }
    }

    if (showAddLessonDialog) {
        AddLessonDialog(
            students = students.filterNot { it.archived },
            families = families,
            tariffs = tariffs,
            lessons = allLessons,
            packages = studentPackages,
            defaultDate = selectedDate,
            onDismiss = { showAddLessonDialog = false },
            onSave = { studentId, date, startMin, duration, rate, type, tariffId, status, paid, payEntirePackage, receivedAmount, credits, notes ->
                viewModel.createAdHocLesson(studentId, date, startMin, duration, rate, type, tariffId, status, paid, payEntirePackage, receivedAmount, credits, notes)
                showAddLessonDialog = false
            }
        )
    }
}

@Composable
private fun AddLessonDialog(
    students: List<Student>,
    families: List<Family>,
    tariffs: List<Tariff>,
    lessons: List<Lesson>,
    packages: List<StudentPackage>,
    defaultDate: LocalDate,
    onDismiss: () -> Unit,
    onSave: (Long, Long, Int, Int, Double, RateType, Long?, LessonStatus, Boolean, Boolean, Double?, Double, String) -> Unit
) {
    // The tariff proposed is the one the student's cycle gives for this date.
    fun usualTariff(studentId: Long): Tariff? =
        students.firstOrNull { it.id == studentId }?.let {
            defaultTariffFor(it, defaultDate.toEpochDay(), tariffs, families.associateBy { f -> f.id })
        } ?: tariffs.minByOrNull { it.id }

    var selectedStudentId by remember { mutableStateOf(students.firstOrNull()?.id ?: 0L) }
    var selectedTariffId by remember { mutableStateOf(usualTariff(selectedStudentId)?.id) }
    var customAmountText by remember { mutableStateOf(usualTariff(selectedStudentId)?.amount?.toString() ?: "") }
    var startMinutes by remember { mutableStateOf(16 * 60) }
    var durationMinutesText by remember { mutableStateOf("60") }
    var isPaid by remember { mutableStateOf(false) }
    var payEntirePackageAdd by remember { mutableStateOf(false) }
    var receivedAmountAddText by remember { mutableStateOf("") }
    var showStudentMenu by remember { mutableStateOf(false) }
    var showTariffMenu by remember { mutableStateOf(false) }
    var credits by remember { mutableStateOf(1.0) }
    var notes by remember { mutableStateOf("") }

    val context = LocalContext.current
    val selectedStudentName = students.firstOrNull { it.id == selectedStudentId }?.name ?: stringResource(R.string.select_student)
    val selectedTariff = tariffs.firstOrNull { it.id == selectedTariffId }
    val parsedAmount = customAmountText.replace(',', '.').toDoubleOrNull()
    val durationMin = durationMinutesText.toIntOrNull() ?: 60
    // One student cannot have two lessons starting at the same time; other clashes are only a warning.
    val day = defaultDate.toEpochDay()
    val timeTaken = lessons.any { it.studentId == selectedStudentId && it.epochDay == day && it.startMinutes == startMinutes }
    val clash = overlappingLesson(lessons, day, startMinutes, durationMin)
    val familyId = students.firstOrNull { it.id == selectedStudentId }?.familyId
    val hasPackages = packages.any { it.studentId == selectedStudentId || (familyId != null && it.familyId == familyId) }

    // A lesson that already ended is recorded as held; a future one stays scheduled (and can't be "paid" yet).
    val hasEnded = defaultDate.atStartOfDay().plusMinutes((startMinutes + durationMin).toLong()).isBefore(LocalDateTime.now())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_lesson)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = stringResource(R.string.date_label, formatDateLabel(defaultDate.toEpochDay())), style = MaterialTheme.typography.bodyMedium)
                Box {
                    OutlinedButton(onClick = { showStudentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.student_label, selectedStudentName))
                    }
                    DropdownMenu(expanded = showStudentMenu, onDismissRequest = { showStudentMenu = false }) {
                        students.forEach { student ->
                            DropdownMenuItem(
                                text = { Text(student.name) },
                                onClick = {
                                    selectedStudentId = student.id
                                    usualTariff(student.id)?.let {
                                        selectedTariffId = it.id
                                        customAmountText = it.amount.toString()
                                    }
                                    showStudentMenu = false
                                }
                            )
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { showTariffMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.tariff_label, selectedTariff?.name ?: stringResource(R.string.custom)))
                    }
                    DropdownMenu(expanded = showTariffMenu, onDismissRequest = { showTariffMenu = false }) {
                        tariffs.forEach { tariff ->
                            DropdownMenuItem(
                                text = { Text(tariff.getLabel()) },
                                onClick = {
                                    selectedTariffId = tariff.id
                                    customAmountText = tariff.amount.toString()
                                    showTariffMenu = false
                                }
                            )
                        }
                    }
                }
                OutlinedButton(onClick = {
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> startMinutes = hour * 60 + minute },
                        startMinutes / 60,
                        startMinutes % 60,
                        true
                    ).show()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.start_time, formatTime(startMinutes)))
                }
                if (timeTaken) {
                    Text(text = stringResource(R.string.time_taken), color = MaterialTheme.colorScheme.error)
                } else if (clash != null) {
                    val other = students.firstOrNull { it.id == clash.studentId }?.name ?: "?"
                    Text(
                        text = stringResource(R.string.overlap_warning, other, formatTime(clash.startMinutes)),
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = durationMinutesText,
                    onValueChange = { durationMinutesText = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.duration_min)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customAmountText,
                    onValueChange = { customAmountText = it },
                    label = { Text(stringResource(R.string.amount_eur)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                if (hasPackages || selectedTariff?.type == RateType.PACKAGE) {
                    CreditsChooser(credits = credits, onChange = { credits = it })
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.lesson_notes)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (hasEnded) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
                        Text(stringResource(R.string.paid))
                    }
                    // A hand-typed amount is a single charge even when a package tariff is selected.
                    val isPackagePrice = selectedTariff?.type == RateType.PACKAGE && parsedAmount == selectedTariff.amount
                    if (isPaid && !isPackagePrice) {
                        OutlinedTextField(
                            value = receivedAmountAddText,
                            onValueChange = { receivedAmountAddText = it },
                            label = { Text(stringResource(R.string.received_amount)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedStudentId != 0L && parsedAmount != null && parsedAmount >= 0 && durationMin > 0 && !timeTaken,
                onClick = {
                    val received = receivedAmountAddText.replace(',', '.').toDoubleOrNull()
                    onSave(
                        selectedStudentId,
                        defaultDate.toEpochDay(),
                        startMinutes,
                        durationMin,
                        parsedAmount ?: 0.0,
                        selectedTariff?.type ?: RateType.PER_HOUR,
                        selectedTariffId,
                        if (hasEnded) LessonStatus.DONE else LessonStatus.SCHEDULED,
                        hasEnded && isPaid,
                        false,
                        received,
                        credits,
                        notes.trim()
                    )
                }
            ) { Text(text = stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun DayCell(
    dayNumber: Int,
    selected: Boolean,
    isToday: Boolean,
    lessons: List<Lesson>,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .padding(2.dp)
            .clip(shape)
            .background(if (selected) colorScheme.primaryContainer else Color.Transparent)
            .then(if (isToday) Modifier.border(1.dp, colorScheme.primary, shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "$dayNumber", fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                lessons.take(4).forEach { lesson ->
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(getDotColor(lesson, colorScheme)))
                }
            }
        }
    }
}

private fun getDotColor(lesson: Lesson, colorScheme: ColorScheme): Color = when {
    lesson.status == LessonStatus.SKIPPED -> colorScheme.outline
    lesson.status == LessonStatus.DONE && !lesson.paid -> colorScheme.error
    lesson.status == LessonStatus.DONE -> Color(0xFF2E7D32)
    else -> colorScheme.primary
}

/** One lesson card: used by the calendar and the Due screen. */
@Composable
fun LessonRow(lesson: Lesson, studentName: String, showDate: Boolean = true, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val (statusText, color) = when (lesson.status) {
        LessonStatus.SCHEDULED ->
            if (lesson.endDateTime().isBefore(LocalDateTime.now())) stringResource(R.string.status_to_confirm) to colorScheme.tertiary
            else stringResource(R.string.status_scheduled, formatCurrency(lesson.amountDue)) to colorScheme.primary
        LessonStatus.DONE -> when {
            lesson.paid -> stringResource(R.string.status_paid, formatCurrency(lesson.amountDue)) to Color(0xFF2E7D32)
            lesson.amountPaid > 0.0 -> stringResource(R.string.status_partial, formatCurrency(lesson.remaining())) to colorScheme.error
            else -> stringResource(R.string.status_not_paid, formatCurrency(lesson.amountDue)) to colorScheme.error
        }
        LessonStatus.SKIPPED -> stringResource(R.string.status_skipped) to colorScheme.outline
    }
    val timeLabel = "${formatTime(lesson.startMinutes)}–${formatTime(lesson.startMinutes + lesson.durationMinutes)}"

    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = studentName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (showDate) "${formatDateLabel(lesson.epochDay)} · $timeLabel" else timeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lesson.notes.isNotBlank()) {
                    Text(
                        text = lesson.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.size(8.dp))
            Text(text = statusText, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Observes the lesson opened from anywhere in the app and shows the editor dialog. */
@Composable
fun LessonDialogHost(viewModel: MainViewModel) {
    val lesson by viewModel.openLesson.collectAsState()
    val students by viewModel.students.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val studentPackages by viewModel.studentPackages.collectAsState()
    val allLessons by viewModel.allLessons.collectAsState()
    val context = LocalContext.current
    // Asking for a new day and time: null, or whether it is a make-up lesson.
    var newTimeForMakeup by remember { mutableStateOf<Boolean?>(null) }
    val activeLesson = lesson ?: return
    val student = students.firstOrNull { it.id == activeLesson.studentId }
    val studentName = student?.name ?: "?"
    val familyId = student?.familyId

    val tookPlace = activeLesson.status == LessonStatus.DONE ||
        (activeLesson.status == LessonStatus.SCHEDULED && activeLesson.endDateTime().isBefore(LocalDateTime.now()))
    val studentPkgs = studentPackages.filter { pkg ->
        pkg.studentId == activeLesson.studentId || (familyId != null && pkg.familyId == familyId)
    }

    LessonSheet(
        lesson = activeLesson,
        studentName = studentName,
        tariffs = tariffs,
        packages = studentPkgs,
        onDismiss = { viewModel.openLessonId.value = null },
        onSave = { edit ->
            if (edit.packageId != null) {
                viewModel.closeLessonFromPackage(
                    activeLesson.id, edit.rate, edit.type, edit.tariffId, edit.credits, edit.notes, edit.packageId
                )
            } else {
                viewModel.closeLesson(
                    activeLesson.id, edit.status, edit.rate, edit.type, edit.tariffId, edit.paid,
                    edit.payEntirePackage, edit.received, edit.credits, edit.notes
                )
            }
            viewModel.openLessonId.value = null
        },
        onMove = { newTimeForMakeup = false },
        onMakeup = { newTimeForMakeup = true },
        onDelete = {
            viewModel.deleteLesson(activeLesson.id)
            viewModel.openLessonId.value = null
        },
        onSaveTariff = { tariff, onSaved -> viewModel.saveTariff(tariff, onSaved) },
        onRemoveFromPackage = { viewModel.assignLessonToPackage(activeLesson.id, null) },
        onMarkPackagePaid = { viewModel.markPackagePaid(it) }
    )

    val makeup = newTimeForMakeup
    if (makeup != null) {
        DateTimeDialog(
            title = stringResource(if (makeup) R.string.makeup_lesson else R.string.reschedule_lesson),
            initialDay = if (makeup) activeLesson.epochDay + 7 else activeLesson.epochDay,
            initialMinutes = activeLesson.startMinutes,
            warning = { day, start ->
                val exceptId = if (makeup) 0L else activeLesson.id
                overlappingLesson(allLessons, day, start, activeLesson.durationMinutes, exceptId)?.let { other ->
                    val name = students.firstOrNull { it.id == other.studentId }?.name ?: "?"
                    context.getString(R.string.overlap_warning, name, formatTime(other.startMinutes))
                }
            },
            onDismiss = { newTimeForMakeup = null },
            onConfirm = { day, start ->
                val done: (Boolean) -> Unit = { ok ->
                    if (!ok) Toast.makeText(context, R.string.time_taken, Toast.LENGTH_LONG).show()
                }
                if (makeup) viewModel.bookMakeup(activeLesson.id, day, start, done)
                else viewModel.rescheduleLesson(activeLesson.id, day, start, done)
                newTimeForMakeup = null
                viewModel.openLessonId.value = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TariffDialog(
    initialAmount: Double = 0.0,
    initialRateType: RateType = RateType.PER_HOUR,
    onDismiss: () -> Unit,
    onSave: (Tariff) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf(if (initialAmount > 0.0) initialAmount.toString() else "") }
    var rateType by remember { mutableStateOf(initialRateType) }
    var packageLessonsText by remember { mutableStateOf("4") }
    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val parsedPackageLessons = packageLessonsText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_tariff)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.tariff_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.amount_eur)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = rateType == RateType.PER_HOUR,
                        onClick = { rateType = RateType.PER_HOUR },
                        label = { Text(stringResource(R.string.per_hour)) }
                    )
                    FilterChip(
                        selected = rateType == RateType.PER_LESSON,
                        onClick = { rateType = RateType.PER_LESSON },
                        label = { Text(stringResource(R.string.per_lesson)) }
                    )
                    FilterChip(
                        selected = rateType == RateType.PACKAGE,
                        onClick = { rateType = RateType.PACKAGE },
                        label = { Text(stringResource(R.string.package_type)) }
                    )
                }
                if (rateType == RateType.PACKAGE) {
                    OutlinedTextField(
                        value = packageLessonsText,
                        onValueChange = { packageLessonsText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.lessons_in_package)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && parsedAmount != null && (rateType != RateType.PACKAGE || parsedPackageLessons > 0),
                onClick = {
                    onSave(
                        Tariff(
                            name = name.trim(),
                            amount = parsedAmount ?: 0.0,
                            type = rateType,
                            packageLessons = if (rateType == RateType.PACKAGE) parsedPackageLessons else 4
                        )
                    )
                }
            ) { Text(text = stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.cancel)) }
        }
    )
}
