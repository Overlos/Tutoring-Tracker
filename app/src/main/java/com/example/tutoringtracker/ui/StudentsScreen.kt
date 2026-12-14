package com.example.tutoringtracker.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Family
import com.example.tutoringtracker.data.Holiday
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.SlotDraft
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.BalanceCalculator
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private fun getDayName(dayOfWeekValue: Int): String =
    DayOfWeek.of(dayOfWeekValue).getDisplayName(TextStyle.SHORT, Locale.getDefault())

@Composable
fun HelpInfoButton(title: String, description: String) {
    var showInfo by remember { mutableStateOf(false) }
    IconButton(onClick = { showInfo = true }) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary
        )
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(title) },
            text = { Text(description) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.ok)) }
            }
        )
    }
}

@Composable
fun StudentsScreen(
    viewModel: MainViewModel,
    onStudentClick: (Long) -> Unit,
    onEditStudent: (Long) -> Unit
) {
    val students by viewModel.students.collectAsState()
    val families by viewModel.families.collectAsState()
    val slots by viewModel.slots.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val unpaidLessons by viewModel.unpaid.collectAsState()
    val studentDebits by viewModel.studentDebits.collectAsState()
    val studentPackages by viewModel.studentPackages.collectAsState()
    val advancePayments by viewModel.advancePayments.collectAsState()
    val allLessons by viewModel.allLessons.collectAsState()
    val familiesMap = families.associateBy { it.id }

    var query by rememberSaveable { mutableStateOf("") }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showFamilies by remember { mutableStateOf(false) }
    val anyArchived = students.any { it.archived }
    // Matches the student's name or phone number, or the family name.
    val shown = students.filter { student ->
        (showArchived || !student.archived) && (
            query.isBlank() || student.name.contains(query.trim(), ignoreCase = true) ||
                student.phone.contains(query.trim()) ||
                familiesMap[student.familyId]?.name?.contains(query.trim(), ignoreCase = true) == true
            )
    }

    val balances = remember(students, families, unpaidLessons, studentDebits, studentPackages, advancePayments, allLessons) {
        BalanceCalculator.compute(
            students = students,
            families = families,
            unpaidLessons = unpaidLessons,
            creditPaidLessons = allLessons.filter { it.creditApplied > 0.0 },
            debits = studentDebits,
            packages = studentPackages,
            advances = advancePayments
        )
    }
    val balanceMap = balances.associateBy { it.key }

    Box(modifier = Modifier.fillMaxSize()) {
        if (students.isEmpty()) {
            Text(
                text = stringResource(R.string.students_empty),
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.outline
            )
        }
        LazyColumn(
            // Room below the last card, so the add button never covers it.
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (students.isNotEmpty()) {
                item(key = "search") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(R.string.search_students)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (anyArchived) {
                                FilterChip(
                                    selected = showArchived,
                                    onClick = { showArchived = !showArchived },
                                    label = { Text(stringResource(R.string.show_archived)) }
                                )
                            }
                            if (families.isNotEmpty()) {
                                TextButton(onClick = { showFamilies = true }) {
                                    Text(stringResource(R.string.family_manage))
                                }
                            }
                        }
                    }
                }
            }
            items(shown, key = { it.id }) { student ->
                val studentSlots = slots.filter { it.studentId == student.id }
                    .sortedBy { it.dayOfWeek * 2000 + it.startMinutes }
                val family = student.familyId?.let { familiesMap[it] }
                val cycleStr = family?.tariffCycle.takeIf { !it.isNullOrBlank() } ?: student.tariffCycle
                val tariffLabels = cycleStr.split(",").mapNotNull { it.trim().toLongOrNull() }
                    .mapNotNull { id -> tariffs.firstOrNull { it.id == id }?.getLabel() }
                val scopeKey = BalanceCalculator.scopeKey(student.familyId, student.id)
                val balance = balanceMap[scopeKey]

                Card(modifier = Modifier.fillMaxWidth().clickable { onStudentClick(student.id) }) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (student.archived) stringResource(R.string.join_dot, student.name, stringResource(R.string.archived))
                                else student.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (family != null) {
                                Text(
                                    text = stringResource(R.string.family_label, family.name),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            IconButton(onClick = { onEditStudent(student.id) }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_student))
                            }
                        }
                        Text(
                            text = if (studentSlots.isEmpty()) stringResource(R.string.no_weekly_slot)
                            else studentSlots.joinToString("  ·  ") { "${getDayName(it.dayOfWeek)} ${formatTime(it.startMinutes)}" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (tariffLabels.isNotEmpty()) {
                            Text(
                                text = tariffLabels.joinToString("  →  ") + if (tariffLabels.size > 1) "  " + stringResource(R.string.loop) else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        if (balance != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (balance.net > 0.0) {
                                    Text(
                                        text = stringResource(R.string.still_due, formatCurrency(balance.net)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.paid_in_full),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (balance.credit > 0.0) {
                                    Text(
                                        text = stringResource(R.string.advance_credit_balance, formatCurrency(balance.credit)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { onEditStudent(0L) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_student))
        }
    }

    if (showFamilies) {
        ManageFamiliesDialog(
            families = families,
            students = students,
            onRename = { family, newName -> viewModel.saveFamily(family.copy(name = newName)) },
            onDelete = { viewModel.deleteFamily(it.id) },
            onDismiss = { showFamilies = false }
        )
    }
}

@Composable
private fun ManageFamiliesDialog(
    families: List<Family>,
    students: List<Student>,
    onRename: (Family, String) -> Unit,
    onDelete: (Family) -> Unit,
    onDismiss: () -> Unit
) {
    var toRename by remember { mutableStateOf<Family?>(null) }
    var toDelete by remember { mutableStateOf<Family?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.family_manage)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                families.forEach { family ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = family.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = students.filter { it.familyId == family.id }.joinToString(", ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        IconButton(onClick = { toRename = family }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.rename_family))
                        }
                        IconButton(onClick = { toDelete = family }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )

    toRename?.let { family ->
        RenameFamilyDialog(
            initialName = family.name,
            onDismiss = { toRename = null },
            onRename = { newName ->
                onRename(family, newName)
                toRename = null
            }
        )
    }
    toDelete?.let { family ->
        ConfirmDialog(
            message = stringResource(R.string.family_delete_confirm, family.name),
            onConfirm = {
                onDelete(family)
                // Close the list too, so the undo bar can be reached.
                onDismiss()
            },
            onDismiss = { toDelete = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentEditScreen(viewModel: MainViewModel, studentId: Long, onDone: () -> Unit, onDeleted: () -> Unit = onDone) {
    val tariffs by viewModel.tariffs.collectAsState()
    val families by viewModel.families.collectAsState()
    val allPackages by viewModel.studentPackages.collectAsState()
    val allSlots by viewModel.slots.collectAsState()
    val allStudents by viewModel.students.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var familyId by remember { mutableStateOf<Long?>(null) }
    var cycleStartEpochDay by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    // The cycle start date as it was when the student was opened: the "generate past lessons?" question
    // is only asked when this date is changed (or for a new student), not at every save.
    var loadedCycleStart by remember { mutableStateOf<Long?>(null) }
    var restartCycle by remember { mutableStateOf(false) }
    var activeCycle by remember { mutableStateOf(true) }
    var archived by remember { mutableStateOf(false) }
    val slotDrafts = remember { mutableStateListOf<SlotDraft>() }
    val tariffCycleIds = remember { mutableStateListOf<Long>() }
    val studentHolidays = remember { mutableStateListOf<Holiday>() }

    var showSlotDialog by remember { mutableStateOf(false) }
    var showTariffMenu by remember { mutableStateOf(false) }
    var showFamilyMenu by remember { mutableStateOf(false) }
    var showCreateFamilyDialog by remember { mutableStateOf(false) }
    var showRenameFamilyDialog by remember { mutableStateOf(false) }
    var showNewTariffDialog by remember { mutableStateOf(false) }
    var showCycleDatePicker by remember { mutableStateOf(false) }
    var showPastDatePrompt by remember { mutableStateOf(false) }
    var showHolidayDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val familiesMap = families.associateBy { it.id }

    LaunchedEffect(studentId) {
        if (studentId != 0L) {
            viewModel.getStudent(studentId)?.let { student ->
                name = student.name
                phone = student.phone
                notes = student.notes
                familyId = student.familyId
                archived = student.archived
                // Read the family straight from the database: the families list may not have loaded yet.
                val family = student.familyId?.let { viewModel.getFamily(it) }
                val cycleStr = family?.tariffCycle?.takeIf { it.isNotBlank() } ?: student.tariffCycle
                cycleStartEpochDay = family?.cycleStartEpochDay ?: student.cycleStartEpochDay
                activeCycle = family?.activeCycle ?: student.activeCycle
                loadedCycleStart = cycleStartEpochDay
                tariffCycleIds.clear()
                tariffCycleIds.addAll(cycleStr.split(",").mapNotNull { it.trim().toLongOrNull() })
            }
            slotDrafts.clear()
            slotDrafts.addAll(viewModel.getSlotsOf(studentId).map { SlotDraft(it.dayOfWeek, it.startMinutes, it.durationMinutes) })
            studentHolidays.clear()
            studentHolidays.addAll(viewModel.getHolidaysOf(studentId))
        }
    }

    var showPackagePaymentDialog by remember { mutableStateOf(false) }
    var pendingPackagePaidMap by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }

    /** Package tariffs of the cycle that have no package yet: only these need a "paid or not" answer. */
    fun missingPackageTariffs(): List<Tariff> {
        // With the cycle switched off or the student archived no package is created, so there is nothing to ask.
        if (!activeCycle || archived) return emptyList()
        val existing = allPackages.filter {
            if (familyId != null) it.familyId == familyId else (it.studentId == studentId && it.familyId == null)
        }
        val have = existing.groupingBy { it.tariffId }.eachCount()
        val seen = HashMap<Long, Int>()
        val missing = mutableListOf<Tariff>()
        for (id in tariffCycleIds) {
            val tariff = tariffs.firstOrNull { it.id == id && it.type == RateType.PACKAGE } ?: continue
            val n = (seen[id] ?: 0) + 1
            seen[id] = n
            if ((have[id] ?: 0) < n) missing.add(tariff)
        }
        return missing.distinctBy { it.id }
    }

    fun needsPastDatePrompt(): Boolean =
        !archived && cycleStartEpochDay < LocalDate.now().toEpochDay() && (studentId == 0L || cycleStartEpochDay != loadedCycleStart)

    val saveStudentAction: (Boolean) -> Unit = { generatePast ->
        val finalCycle = tariffCycleIds.joinToString(",")
        // The repository also updates the family's shared cycle, in the same step as the student.
        viewModel.saveStudentWithPackages(
            Student(
                id = studentId,
                familyId = familyId,
                name = name.trim(),
                phone = phone.trim(),
                notes = notes.trim(),
                tariffCycle = finalCycle,
                cycleStartEpochDay = cycleStartEpochDay,
                activeCycle = activeCycle,
                archived = archived
            ),
            slotDrafts.toList(),
            restartCycle,
            generatePast,
            pendingPackagePaidMap,
            // Existing students save their holidays as soon as they are added; a new one saves them now.
            if (studentId == 0L) studentHolidays.toList() else null
        )
        onDone()
    }

    val continueAfterPackages: () -> Unit = {
        if (needsPastDatePrompt()) showPastDatePrompt = true else saveStudentAction(false)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(if (studentId == 0L) R.string.new_student else R.string.edit_student))
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_up)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card 1: Basic Info
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = stringResource(R.string.name), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(stringResource(R.string.phone_optional)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(stringResource(R.string.notes_optional)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (studentId != 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(text = stringResource(R.string.archive_student), modifier = Modifier.weight(1f))
                            Switch(checked = archived, onCheckedChange = { archived = it })
                        }
                    }
                }
            }

            // Card 2: Family & Schedule
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(text = stringResource(R.string.family_group), style = MaterialTheme.typography.titleMedium)
                        HelpInfoButton(
                            title = stringResource(R.string.help_family_title),
                            description = stringResource(R.string.help_family_desc)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            val currentFamilyName = familyId?.let { familiesMap[it]?.name } ?: stringResource(R.string.no_family)
                            OutlinedButton(onClick = { showFamilyMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(text = stringResource(R.string.family_label, currentFamilyName))
                            }
                            DropdownMenu(expanded = showFamilyMenu, onDismissRequest = { showFamilyMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.no_family)) },
                                    onClick = {
                                        familyId = null
                                        showFamilyMenu = false
                                    }
                                )
                                families.forEach { fam ->
                                    DropdownMenuItem(
                                        text = { Text(fam.name) },
                                        onClick = {
                                            familyId = fam.id
                                            // Take over the family's shared cycle - unless it has none yet,
                                            // in which case the cycle chosen here becomes the family's.
                                            val familyCycle = fam.tariffCycle.split(",").mapNotNull { it.trim().toLongOrNull() }
                                            if (familyCycle.isNotEmpty()) {
                                                tariffCycleIds.clear()
                                                tariffCycleIds.addAll(familyCycle)
                                                cycleStartEpochDay = fam.cycleStartEpochDay
                                            }
                                            activeCycle = fam.activeCycle
                                            showFamilyMenu = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.create_family)) },
                                    onClick = {
                                        showFamilyMenu = false
                                        showCreateFamilyDialog = true
                                    }
                                )
                            }
                        }
                        if (familyId != null) {
                            IconButton(onClick = { showRenameFamilyDialog = true }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.rename_family))
                            }
                        }
                    }

                    // Weekly Slots
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(text = stringResource(R.string.weekly_slots), style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { showSlotDialog = true }) { Text(stringResource(R.string.add_slot)) }
                    }
                    if (slotDrafts.isEmpty()) {
                        Text(text = stringResource(R.string.no_weekly_slot), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    slotDrafts.forEachIndexed { index, slot ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.slot_line, getDayName(slot.day), formatTime(slot.start), slot.duration),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { slotDrafts.removeAt(index) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.remove_slot))
                            }
                        }
                    }
                }
            }

            // Card 3: Tariffs & Cycle
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(text = stringResource(R.string.tariff), style = MaterialTheme.typography.titleMedium)
                        HelpInfoButton(
                            title = stringResource(R.string.help_cycle_title),
                            description = stringResource(R.string.help_cycle_desc)
                        )
                    }
                    Text(
                        text = if (familyId != null) stringResource(R.string.shared_family_tariff) else stringResource(R.string.tariff_cycle_help),
                        style = MaterialTheme.typography.bodySmall
                    )

                    // Cycle Start Date
                    OutlinedButton(onClick = { showCycleDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.tariff_cycle_start_line, formatDateLabel(cycleStartEpochDay)))
                    }

                    tariffCycleIds.forEachIndexed { index, tariffId ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(
                                    R.string.week_n, index + 1,
                                    tariffs.firstOrNull { it.id == tariffId }?.getLabel() ?: stringResource(R.string.deleted_tariff)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { tariffCycleIds.removeAt(index) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.remove_from_cycle))
                            }
                        }
                    }

                    // Unified Tariff Dropdown (Add tariff to cycle + Add new tariff)
                    Box {
                        OutlinedButton(onClick = { showTariffMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.add_tariff_to_cycle))
                        }
                        DropdownMenu(expanded = showTariffMenu, onDismissRequest = { showTariffMenu = false }) {
                            tariffs.forEach { tariff ->
                                DropdownMenuItem(
                                    text = { Text(tariff.getLabel()) },
                                    onClick = {
                                        tariffCycleIds.add(tariff.id)
                                        showTariffMenu = false
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_new_tariff)) },
                                onClick = {
                                    showTariffMenu = false
                                    showNewTariffDialog = true
                                }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.active_cycle), modifier = Modifier.weight(1f))
                        Switch(checked = activeCycle, onCheckedChange = { activeCycle = it })
                    }

                    if (studentId != 0L && tariffCycleIds.size > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restartCycle, onCheckedChange = { restartCycle = it })
                            Text(text = stringResource(R.string.restart_cycle))
                        }
                    }
                }
            }

            // Card 4: Holidays
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = stringResource(R.string.holiday_ranges), style = MaterialTheme.typography.titleMedium)
                            HelpInfoButton(
                                title = stringResource(R.string.help_holiday_title),
                                description = stringResource(R.string.help_holiday_desc)
                            )
                        }
                        OutlinedButton(onClick = { showHolidayDatePicker = true }) { Text(stringResource(R.string.add_holiday_range)) }
                    }
                    if (studentHolidays.isEmpty()) {
                        Text(text = stringResource(R.string.no_holidays), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    studentHolidays.forEachIndexed { index, holiday ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${formatDateLabel(holiday.startEpochDay)} → ${formatDateLabel(holiday.endEpochDay)}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            IconButton(onClick = {
                                studentHolidays.removeAt(index)
                                if (studentId != 0L) {
                                    viewModel.deleteHoliday(holiday)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.remove_holiday))
                            }
                        }
                    }
                }
            }

            // Action Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        if (missingPackageTariffs().any { it.id !in pendingPackagePaidMap }) {
                            showPackagePaymentDialog = true
                        } else {
                            continueAfterPackages()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.save)) }

                if (studentId != 0L) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.delete))
                    }
                }
                TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            }
        }
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_student),
            onConfirm = {
                viewModel.deleteStudent(studentId)
                onDeleted()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showPackagePaymentDialog) {
        PackagePaymentPromptDialog(
            packageTariffs = missingPackageTariffs(),
            onDismiss = { showPackagePaymentDialog = false },
            onConfirm = { paidMap ->
                pendingPackagePaidMap = pendingPackagePaidMap + paidMap
                showPackagePaymentDialog = false
                continueAfterPackages()
            }
        )
    }

    if (showSlotDialog) {
        SlotDialog(
            warning = { slot ->
                fun clashes(day: Int, start: Int, duration: Int) =
                    day == slot.day && start < slot.start + slot.duration && slot.start < start + duration

                // Another current student's weekly lesson, or one already listed here, at the same time.
                val others = allStudents.filter { it.id != studentId && !it.archived }.associateBy { it.id }
                val other = allSlots.firstOrNull { it.studentId in others && clashes(it.dayOfWeek, it.startMinutes, it.durationMinutes) }
                val own = slotDrafts.firstOrNull { clashes(it.day, it.start, it.duration) }
                when {
                    other != null -> context.getString(
                        R.string.overlap_warning, others[other.studentId]?.name ?: "?", formatTime(other.startMinutes)
                    )
                    own != null -> context.getString(R.string.overlap_warning, name.ifBlank { "?" }, formatTime(own.start))
                    else -> null
                }
            },
            onDismiss = { showSlotDialog = false },
            onAddSlot = { slot ->
                // The same day and time twice would be one lesson billed twice.
                if (slotDrafts.none { it.day == slot.day && it.start == slot.start }) slotDrafts.add(slot)
                showSlotDialog = false
            }
        )
    }

    if (showNewTariffDialog) {
        StudentTariffDialog(
            onDismiss = { showNewTariffDialog = false },
            onSave = { newTariff ->
                // The new tariff joins the cycle as soon as it has been saved (its id is known only then).
                viewModel.saveTariff(newTariff) { newId -> tariffCycleIds.add(newId) }
                showNewTariffDialog = false
            }
        )
    }

    if (showPastDatePrompt) {
        AlertDialog(
            onDismissRequest = { showPastDatePrompt = false },
            title = { Text(stringResource(R.string.past_date_prompt_title)) },
            text = { Text(stringResource(R.string.past_date_prompt_desc)) },
            confirmButton = {
                TextButton(onClick = { showPastDatePrompt = false; saveStudentAction(true) }) {
                    Text(stringResource(R.string.yes_generate))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPastDatePrompt = false; saveStudentAction(false) }) {
                    Text(stringResource(R.string.no_skip))
                }
            }
        )
    }

    if (showCreateFamilyDialog) {
        CreateFamilyDialog(
            defaultName = name.ifBlank { stringResource(R.string.default_family_name) },
            onDismiss = { showCreateFamilyDialog = false },
            onCreate = { famName ->
                viewModel.saveFamily(Family(name = famName, tariffCycle = tariffCycleIds.joinToString(","), cycleStartEpochDay = cycleStartEpochDay)) { newId ->
                    familyId = newId
                }
                showCreateFamilyDialog = false
            }
        )
    }

    if (showRenameFamilyDialog) {
        val currentFam = familyId?.let { familiesMap[it] }
        if (currentFam != null) {
            RenameFamilyDialog(
                initialName = currentFam.name,
                onDismiss = { showRenameFamilyDialog = false },
                onRename = { newName ->
                    viewModel.saveFamily(currentFam.copy(name = newName))
                    showRenameFamilyDialog = false
                }
            )
        }
    }

    if (showCycleDatePicker) {
        AppDatePickerDialog(
            initialEpochDay = cycleStartEpochDay,
            onDismiss = { showCycleDatePicker = false },
            onConfirm = { epochDay ->
                cycleStartEpochDay = epochDay
                showCycleDatePicker = false
            }
        )
    }

    if (showHolidayDatePicker) {
        HolidayRangePickerDialog(
            onDismiss = { showHolidayDatePicker = false },
            onConfirm = { startEpoch, endEpoch ->
                val holiday = Holiday(studentId = studentId, startEpochDay = startEpoch, endEpochDay = endEpoch)
                if (studentId != 0L) {
                    // Saved right away; the list is then re-read so the new row has its real id
                    // (without it, removing the row in this same session deleted nothing).
                    scope.launch {
                        viewModel.saveHoliday(holiday).join()
                        studentHolidays.clear()
                        studentHolidays.addAll(viewModel.getHolidaysOf(studentId))
                    }
                } else {
                    studentHolidays.add(holiday)
                }
                showHolidayDatePicker = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentTariffDialog(
    onDismiss: () -> Unit,
    onSave: (Tariff) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var rateType by remember { mutableStateOf(RateType.PER_HOUR) }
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
                    singleLine = true
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.amount_eur)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && parsedAmount != null && (rateType != RateType.PACKAGE || parsedPackageLessons > 0),
                onClick = { onSave(Tariff(name = name.trim(), amount = parsedAmount ?: 0.0, type = rateType, packageLessons = if (rateType == RateType.PACKAGE) parsedPackageLessons else 4)) }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun CreateFamilyDialog(defaultName: String, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var famName by remember { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_family)) },
        text = {
            OutlinedTextField(
                value = famName,
                onValueChange = { famName = it },
                label = { Text(stringResource(R.string.family_name_prompt)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = famName.isNotBlank(),
                onClick = { onCreate(famName.trim()) }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun RenameFamilyDialog(initialName: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var famName by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_family)) },
        text = {
            OutlinedTextField(
                value = famName,
                onValueChange = { famName = it },
                label = { Text(stringResource(R.string.family_name_prompt)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = famName.isNotBlank(),
                onClick = { onRename(famName.trim()) }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppDatePickerDialog(
    initialEpochDay: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = LocalDate.ofEpochDay(initialEpochDay).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                datePickerState.selectedDateMillis?.let { millis ->
                    val epochDay = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()
                    onConfirm(epochDay)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}

/**
 * Pick the first and the last day of the holiday. Tap "Start" or "End" to choose which one the calendar
 * below is editing; both are kept, and Save confirms them together (an end before the start becomes the start).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HolidayRangePickerDialog(
    onDismiss: () -> Unit,
    onConfirm: (Long, Long) -> Unit
) {
    var startEpoch by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    var endEpoch by remember { mutableStateOf(LocalDate.now().plusDays(7).toEpochDay()) }
    var pickingStart by remember { mutableStateOf(true) }

    // A fresh picker each time the person switches between Start and End, showing that date.
    val datePickerState = key(pickingStart) {
        rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(if (pickingStart) startEpoch else endEpoch)
                .atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        )
    }
    LaunchedEffect(datePickerState.selectedDateMillis, pickingStart) {
        datePickerState.selectedDateMillis?.let { millis ->
            val epochDay = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()
            if (pickingStart) startEpoch = epochDay else endEpoch = epochDay
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_holiday_range)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.holiday_start, formatDateLabel(startEpoch)),
                    color = if (pickingStart) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (pickingStart) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().clickable { pickingStart = true }.padding(vertical = 4.dp)
                )
                Text(
                    text = stringResource(R.string.holiday_end, formatDateLabel(endEpoch)),
                    color = if (!pickingStart) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (!pickingStart) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().clickable { pickingStart = false }.padding(vertical = 4.dp)
                )
                DatePicker(state = datePickerState)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(startEpoch, maxOf(startEpoch, endEpoch)) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotDialog(warning: (SlotDraft) -> String?, onDismiss: () -> Unit, onAddSlot: (SlotDraft) -> Unit) {
    val context = LocalContext.current
    var dayOfWeekValue by remember { mutableStateOf(1) }
    var startMinutes by remember { mutableStateOf(16 * 60) }
    var durationMinutesText by remember { mutableStateOf("60") }
    val current = SlotDraft(
        day = dayOfWeekValue,
        start = startMinutes,
        duration = (durationMinutesText.toIntOrNull() ?: 60).coerceAtLeast(5)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_slot)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { dayOfWeek ->
                        FilterChip(
                            selected = dayOfWeekValue == dayOfWeek.value,
                            onClick = { dayOfWeekValue = dayOfWeek.value },
                            label = { Text(dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())) }
                        )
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
                }) {
                    Text(stringResource(R.string.start_time, formatTime(startMinutes)))
                }
                OutlinedTextField(
                    value = durationMinutesText,
                    onValueChange = { durationMinutesText = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.duration_min)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                warning(current)?.let { Text(text = it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAddSlot(current) }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun PackagePaymentPromptDialog(
    packageTariffs: List<Tariff>,
    onDismiss: () -> Unit,
    onConfirm: (Map<Long, Boolean>) -> Unit
) {
    var paidMap by remember { mutableStateOf(packageTariffs.associate { it.id to true }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.package_payment_prompt_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.package_payment_prompt_desc), style = MaterialTheme.typography.bodyMedium)
                packageTariffs.forEach { tariff ->
                    val isChecked = paidMap[tariff.id] ?: true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.join_dot, tariff.name, formatCurrency(tariff.amount)),
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                paidMap = paidMap.toMutableMap().apply { put(tariff.id, checked) }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(paidMap) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
