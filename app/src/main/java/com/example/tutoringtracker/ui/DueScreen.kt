package com.example.tutoringtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.BalanceCalculator
import com.example.tutoringtracker.data.PaymentLog
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.StudentDebit
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.remaining
import java.time.LocalDate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.tutoringtracker.data.ScopeBalance
import com.example.tutoringtracker.data.hasRoom
import com.example.tutoringtracker.data.formatTime
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DueScreen(
    viewModel: MainViewModel,
    onOpenReports: () -> Unit,
    onOpenPackages: () -> Unit,
    onEditStudent: (Long) -> Unit
) {
    val unpaidLessons by viewModel.unpaid.collectAsState()
    val pendingLessons by viewModel.pending.collectAsState()
    val students by viewModel.students.collectAsState()
    val families by viewModel.families.collectAsState()
    val advancePayments by viewModel.advancePayments.collectAsState()
    val studentDebits by viewModel.studentDebits.collectAsState()
    val payments by viewModel.payments.collectAsState()
    val studentPackages by viewModel.studentPackages.collectAsState()
    val allLessons by viewModel.allLessons.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val monthlyIncome by viewModel.monthlyIncome.collectAsState()
    val yearlyIncome by viewModel.yearlyIncome.collectAsState()
    val offers = packageOffers(viewModel)

    var showPaymentDialog by remember { mutableStateOf(false) }
    var showDebitDialog by remember { mutableStateOf(false) }
    var showPackageDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var showPending by rememberSaveable { mutableStateOf(false) }
    var openPayer by rememberSaveable { mutableStateOf<String?>(null) }
    var paymentToDelete by remember { mutableStateOf<PaymentLog?>(null) }
    // The payer ("s<id>" or "f<id>") whose lessons are about to be marked paid all at once.
    var markAllTarget by remember { mutableStateOf<ScopeBalance?>(null) }

    val context = LocalContext.current
    val resources = context.resources
    val studentsMap = students.associateBy { it.id }
    val studentNames = students.associate { it.id to it.name }

    // Per payer (a student, or a whole family): one student's advance never reduces another one's debt.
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
    val totalAmountDue = balances.sumOf { it.net }
    val totalAdvanceCredit = balances.sumOf { it.credit }
    val owing = balances.filter { it.net > 0.0 }.sortedByDescending { it.net }
    val today = LocalDate.now().toEpochDay()
    val packagesInUse = studentPackages.count { it.hasRoom(today) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.tab_due),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(onClick = { overflow = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.pk_more))
                    }
                    DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.payment_history)) },
                            onClick = { overflow = false; showHistoryDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reports_title)) },
                            onClick = { overflow = false; onOpenReports() }
                        )
                    }
                }
            }
        }

        item(key = "total") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = stringResource(R.string.total_due_title), style = MaterialTheme.typography.labelLarge)
                Text(
                    text = formatCurrency(totalAmountDue),
                    style = MaterialTheme.typography.displaySmall,
                    color = if (totalAmountDue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.monthly_income, formatCurrency(monthlyIncome)),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.yearly_income, formatCurrency(yearlyIncome)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (totalAdvanceCredit > 0.0) {
                    Text(
                        text = stringResource(R.string.advance_credit_balance, formatCurrency(totalAdvanceCredit)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { showPaymentDialog = true }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.receive_payment))
                }
                Box {
                    FilledTonalButton(onClick = { addMenu = true }) { Text(stringResource(R.string.add_more)) }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.pk_sell)) },
                            onClick = { addMenu = false; showPackageDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_debit)) },
                            onClick = { addMenu = false; showDebitDialog = true }
                        )
                    }
                }
            }
        }

        item(key = "packages") {
            Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPackages)) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(R.string.pk_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.pk_row, packagesInUse, offers.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (offers.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }

        if (pendingLessons.isNotEmpty()) {
            item(key = "pending-title") {
                FilledTonalButton(onClick = { showPending = !showPending }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pending_count, pendingLessons.size))
                }
            }
            if (showPending) {
                items(pendingLessons, key = { "p${it.id}" }) { lesson ->
                    LessonRow(
                        lesson = lesson,
                        studentName = studentNames[lesson.studentId] ?: "?",
                        onClick = { viewModel.openLessonId.value = lesson.id }
                    )
                }
            }
        }

        if (owing.isNotEmpty()) {
            item(key = "owes-title") {
                Text(
                    text = stringResource(R.string.who_owes_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(owing, key = { "owes_${it.key}" }) { balance ->
                val everyone = students.filter {
                    if (balance.isFamily) it.familyId == balance.id else it.id == balance.id
                }
                // In a family, leave out archived siblings unless all of them are.
                val members = everyone.filterNot { it.archived }.ifEmpty { everyone }
                val phone = members.firstOrNull { it.phone.isNotBlank() }?.phone.orEmpty()
                val names = members.joinToString(", ") { it.name }
                val expanded = openPayer == balance.key

                val parts = mutableListOf<String>()
                if (balance.unpaidLessons.isNotEmpty()) {
                    parts.add(resources.getQuantityString(R.plurals.lessons_count, balance.unpaidLessons.size, balance.unpaidLessons.size))
                }
                if (balance.unpaidPackages.isNotEmpty()) parts.add(stringResource(R.string.owes_packages, balance.unpaidPackages.size))
                if (balance.debits.isNotEmpty()) parts.add(stringResource(R.string.owes_charges, balance.debits.size))

                Card(modifier = Modifier.fillMaxWidth().clickable { openPayer = if (expanded) null else balance.key }) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (balance.isFamily) stringResource(R.string.family_label, balance.name) else balance.name,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = parts.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(text = formatCurrency(balance.net), style = MaterialTheme.typography.titleLarge)
                        }
                        if (balance.credit > 0.0) {
                            Text(
                                text = stringResource(R.string.credit_subtracted, formatCurrency(balance.credit)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (expanded) {
                            HorizontalDivider()
                            balance.unpaidLessons.forEach { lesson ->
                                val who = if (balance.isFamily) " · ${studentNames[lesson.studentId].orEmpty()}" else ""
                                OwedLine(
                                    label = "${formatDateLabel(lesson.epochDay)} · ${formatTime(lesson.startMinutes)}$who",
                                    amount = formatCurrency(lesson.remaining()),
                                    actionLabel = stringResource(R.string.open),
                                    onAction = { viewModel.openLessonId.value = lesson.id }
                                )
                            }
                            balance.unpaidPackages.forEach { pkg ->
                                val tariffName = tariffs.firstOrNull { it.id == pkg.tariffId }?.name
                                    ?: stringResource(R.string.package_title)
                                OwedLine(
                                    label = tariffName,
                                    amount = formatCurrency(pkg.remaining()),
                                    actionLabel = stringResource(R.string.mark_paid_short),
                                    onAction = { viewModel.markPackagePaid(pkg) }
                                )
                            }
                            balance.debits.forEach { item ->
                                val who = if (balance.isFamily) " · ${studentNames[item.studentId].orEmpty()}" else ""
                                OwedLine(
                                    label = item.note.ifBlank { stringResource(R.string.manual_debit) } + who,
                                    amount = formatCurrency(item.remaining()),
                                    actionLabel = stringResource(R.string.mark_paid_short),
                                    onAction = { viewModel.markDebitPaid(item) }
                                )
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { openPayer = if (expanded) null else balance.key }) {
                                Text(stringResource(if (expanded) R.string.hide_details else R.string.details))
                            }
                            if (expanded && balance.unpaidLessons.isNotEmpty()) {
                                TextButton(onClick = { markAllTarget = balance }) {
                                    Text(stringResource(R.string.mark_all_paid))
                                }
                            }
                            if (phone.isNotBlank()) {
                                FilledTonalButton(onClick = {
                                    openWhatsApp(
                                        context, phone,
                                        resources.getString(R.string.reminder_text, formatCurrency(balance.net), names)
                                    )
                                }) { Text(stringResource(R.string.remind)) }
                            } else {
                                members.firstOrNull()?.let { first ->
                                    FilledTonalButton(onClick = { onEditStudent(first.id) }) {
                                        Text(stringResource(R.string.add_phone))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (pendingLessons.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.nothing_to_collect),
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }

    if (showPaymentDialog) {
        ReceivePaymentDialog(
            students = students,
            balances = balances,
            onDismiss = { showPaymentDialog = false },
            onConfirm = { studentId, amount, note ->
                viewModel.receivePayment(studentId, amount, note)
                showPaymentDialog = false
            }
        )
    }

    if (showDebitDialog) {
        DebitDialog(
            students = students,
            onDismiss = { showDebitDialog = false },
            onSave = { debit ->
                viewModel.saveDebit(debit)
                showDebitDialog = false
            }
        )
    }

    if (showPackageDialog) {
        PackageSaleDialog(viewModel, initialStudentId = null, onDismiss = { showPackageDialog = false })
    }

    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text(stringResource(R.string.payment_history)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (payments.isEmpty()) {
                        Text(stringResource(R.string.no_payments), color = MaterialTheme.colorScheme.outline)
                    } else {
                        payments.forEach { pay ->
                            // The log keeps a snapshot of the name, so history survives a deleted student.
                            val sName = studentNames[pay.studentId] ?: pay.studentName.ifBlank { "?" }
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(text = sName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(text = formatCurrency(pay.amount), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                            IconButton(onClick = { paymentToDelete = pay }) {
                                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_payment), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                    Text(text = pay.description, style = MaterialTheme.typography.bodyMedium)
                                    Text(text = formatDateLabel(pay.epochDay), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    markAllTarget?.let { (groupKey, groupName) ->
        val id = groupKey.substring(2).toLongOrNull() ?: 0L
        ConfirmDialog(
            message = stringResource(R.string.confirm_mark_all_paid, groupName),
            confirmLabel = stringResource(R.string.mark_all_paid),
            onConfirm = {
                if (groupKey.startsWith("f_")) viewModel.markAllFamilyPaid(id) else viewModel.markAllPaid(id)
            },
            onDismiss = { markAllTarget = null }
        )
    }

    markAllTarget?.let { balance ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_mark_all_paid, balance.name),
            confirmLabel = stringResource(R.string.mark_all_paid),
            onConfirm = {
                if (balance.isFamily) viewModel.markAllFamilyPaid(balance.id) else viewModel.markAllPaid(balance.id)
            },
            onDismiss = { markAllTarget = null }
        )
    }

    paymentToDelete?.let { pay ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_payment),
            onConfirm = { viewModel.deletePayment(pay) },
            onDismiss = { paymentToDelete = null }
        )
    }
}

@Composable
private fun OwedLine(label: String, amount: String, actionLabel: String, onAction: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(text = amount, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
private fun DebitDialog(
    students: List<Student>,
    onDismiss: () -> Unit,
    onSave: (StudentDebit) -> Unit
) {
    var selectedStudentId by remember { mutableStateOf(students.firstOrNull()?.id ?: 0L) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var isPaid by remember { mutableStateOf(false) }
    var showStudentMenu by remember { mutableStateOf(false) }

    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val selectedStudentName = students.firstOrNull { it.id == selectedStudentId }?.name ?: stringResource(R.string.select_student)
    val chargeName = stringResource(R.string.adhoc_charge)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_debit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    OutlinedButton(onClick = { showStudentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.student_label, selectedStudentName))
                    }
                    DropdownMenu(expanded = showStudentMenu, onDismissRequest = { showStudentMenu = false }) {
                        students.forEach { student ->
                            DropdownMenuItem(
                                text = { Text(student.name) },
                                onClick = { selectedStudentId = student.id; showStudentMenu = false }
                            )
                        }
                    }
                }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
                    Text(stringResource(R.string.mark_paid_immediately))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedStudentId != 0L && parsedAmount != null && parsedAmount > 0,
                onClick = {
                    onSave(
                        StudentDebit(
                            studentId = selectedStudentId,
                            amount = parsedAmount ?: 0.0,
                            epochDay = LocalDate.now().toEpochDay(),
                            note = note.trim().ifBlank { chargeName },
                            paid = isPaid
                        )
                    )
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
