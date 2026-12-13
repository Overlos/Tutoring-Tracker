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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.tutoringtracker.data.AdvancePayment
import com.example.tutoringtracker.data.BalanceCalculator
import com.example.tutoringtracker.data.PaymentLog
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.StudentDebit
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.remaining
import java.time.LocalDate

@Composable
fun DueScreen(viewModel: MainViewModel, onOpenReports: () -> Unit) {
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

    var showPaymentDialog by remember { mutableStateOf(false) }
    var showDebitDialog by remember { mutableStateOf(false) }
    var showPackageDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var packageToDelete by remember { mutableStateOf<StudentPackage?>(null) }
    var paymentToDelete by remember { mutableStateOf<PaymentLog?>(null) }
    // The payer ("s_<id>" or "f_<id>") whose lessons are about to be marked paid all at once.
    var markAllTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    val resources = LocalContext.current.resources
    val studentsMap = students.associateBy { it.id }
    val familiesMap = families.associateBy { it.id }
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

    val groupedUnpaid = unpaidLessons.filter { it.packageId == null }.groupBy { lesson ->
        val student = studentsMap[lesson.studentId]
        if (student?.familyId != null) {
            "f_${student.familyId}"
        } else {
            "s_${lesson.studentId}"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "total") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.total_due_title),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = formatCurrency(totalAmountDue),
                        style = MaterialTheme.typography.headlineLarge,
                        color = if (totalAmountDue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    if (totalAdvanceCredit > 0.0) {
                        Text(
                            text = stringResource(R.string.advance_credit_balance, formatCurrency(totalAdvanceCredit)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = stringResource(R.string.monthly_income, formatCurrency(monthlyIncome)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.yearly_income, formatCurrency(yearlyIncome)),
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        OutlinedButton(onClick = { showPaymentDialog = true }) {
                            Text(stringResource(R.string.record_payment))
                        }
                        OutlinedButton(onClick = { showPackageDialog = true }) {
                            Text(stringResource(R.string.purchase_package))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showDebitDialog = true }) {
                            Text(stringResource(R.string.add_debit))
                        }
                        TextButton(onClick = { showHistoryDialog = true }) {
                            Text(stringResource(R.string.payment_history))
                        }
                    }
                    TextButton(onClick = onOpenReports) {
                        Text(stringResource(R.string.reports_title))
                    }
                }
            }
        }

        // Unpaid Packages: every one that is counted in the total above.
        val unpaidPkgs = studentPackages.filter { !it.paid }
        if (unpaidPkgs.isNotEmpty()) {
            item(key = "unpaid-packages-title") {
                Text(
                    text = stringResource(R.string.unpaid_packages_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(unpaidPkgs, key = { "unpaid_pkg_${it.id}" }) { pkg ->
                val ownerName = if (pkg.familyId != null) {
                    stringResource(R.string.family_label, familiesMap[pkg.familyId]?.name ?: "?")
                } else {
                    studentNames[pkg.studentId] ?: "?"
                }
                val tariffName = tariffs.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
                CardRow(
                    title = ownerName,
                    subtitle = stringResource(
                        R.string.join_dot, tariffName,
                        stringResource(R.string.unpaid_package_status, pkg.usedLessons, pkg.totalLessons)
                    ),
                    amount = formatCurrency(pkg.totalPaid),
                    onAction = { viewModel.markPackagePaid(pkg) },
                    actionLabel = stringResource(R.string.paid)
                )
            }
        }

        // Active Paid Packages / Credits
        val activePkgs = studentPackages.filter { it.active && it.paid && it.invalidFromEpochDay == null }
        if (activePkgs.isNotEmpty()) {
            item(key = "packages-title") {
                Text(
                    text = stringResource(R.string.package_credits),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(activePkgs, key = { "pkg_${it.id}" }) { pkg ->
                val ownerName = if (pkg.familyId != null) {
                    stringResource(R.string.family_label, familiesMap[pkg.familyId]?.name ?: "?")
                } else {
                    studentNames[pkg.studentId] ?: "?"
                }
                val tariffName = tariffs.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
                CardRow(
                    title = ownerName,
                    subtitle = stringResource(
                        R.string.join_dot, tariffName,
                        stringResource(R.string.package_status, pkg.usedLessons, pkg.totalLessons)
                    ),
                    amount = formatCurrency(pkg.totalPaid),
                    onAction = { packageToDelete = pkg },
                    actionLabel = stringResource(R.string.delete)
                )
            }
        }

        // Student Debits (Manual / Previous Unpaid Balances)
        val unpaidDebits = studentDebits.filter { !it.paid }
        if (unpaidDebits.isNotEmpty()) {
            item(key = "debits-title") {
                Text(
                    text = stringResource(R.string.student_debits),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(unpaidDebits, key = { "deb_${it.id}" }) { debit ->
                CardRow(
                    title = studentNames[debit.studentId] ?: "?",
                    subtitle = debit.note.ifBlank { stringResource(R.string.manual_debit) },
                    amount = formatCurrency(debit.amount),
                    onAction = { viewModel.saveDebit(debit.copy(paid = true)) },
                    actionLabel = stringResource(R.string.paid)
                )
            }
        }

        if (pendingLessons.isNotEmpty()) {
            item(key = "pending-title") {
                Text(
                    text = stringResource(R.string.to_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(pendingLessons, key = { "p${it.id}" }) { lesson ->
                LessonRow(
                    lesson = lesson,
                    studentName = studentNames[lesson.studentId] ?: "?",
                    onClick = { viewModel.openLessonId.value = lesson.id }
                )
            }
        }

        groupedUnpaid.forEach { (groupKey, lessonList) ->
            val isFamily = groupKey.startsWith("f_")
            val id = groupKey.substring(2).toLongOrNull() ?: 0L
            val groupName = if (isFamily) {
                familiesMap[id]?.name ?: resources.getString(R.string.family_group)
            } else {
                studentNames[id] ?: "?"
            }

            item(key = "h_$groupKey") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isFamily) "$groupName ${resources.getString(R.string.siblings_suffix)}" else groupName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(
                                R.string.join_dot,
                                formatCurrency(lessonList.sumOf { it.remaining() }),
                                resources.getQuantityString(R.plurals.lessons_count, lessonList.size, lessonList.size)
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    TextButton(onClick = { markAllTarget = groupKey to groupName }) {
                        Text(text = stringResource(R.string.mark_all_paid))
                    }
                }
            }
            items(lessonList, key = { "u${it.id}" }) { lesson ->
                LessonRow(
                    lesson = lesson,
                    studentName = studentNames[lesson.studentId] ?: "?",
                    onClick = { viewModel.openLessonId.value = lesson.id }
                )
            }
        }

        if (groupedUnpaid.isEmpty() && pendingLessons.isEmpty() && unpaidDebits.isEmpty() && activePkgs.isEmpty() && unpaidPkgs.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.nothing_to_collect),
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }

    if (showPaymentDialog) {
        UnifiedPaymentDialog(
            students = students,
            onDismiss = { showPaymentDialog = false },
            onSaveAdvance = { payment ->
                viewModel.saveAdvancePayment(payment)
                showPaymentDialog = false
            },
            onSaveAdHoc = { debit ->
                viewModel.saveDebit(debit)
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
        PackagePurchaseDialog(
            students = students,
            tariffs = tariffs,
            onDismiss = { showPackageDialog = false },
            onSave = { pkg ->
                viewModel.savePackage(pkg)
                showPackageDialog = false
            }
        )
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

    packageToDelete?.let { pkg ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_package),
            onConfirm = { viewModel.deletePackage(pkg) },
            onDismiss = { packageToDelete = null }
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
private fun CardRow(
    title: String,
    subtitle: String,
    amount: String,
    onAction: () -> Unit,
    actionLabel: String
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
                Text(text = amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            TextButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
private fun PackagePurchaseDialog(
    students: List<Student>,
    tariffs: List<Tariff>,
    onDismiss: () -> Unit,
    onSave: (StudentPackage) -> Unit
) {
    var selectedStudentId by remember { mutableStateOf(students.firstOrNull()?.id ?: 0L) }
    val packageTariffs = tariffs.filter { it.type == RateType.PACKAGE }
    var selectedTariffId by remember { mutableStateOf(packageTariffs.firstOrNull()?.id ?: 0L) }
    var amountText by remember { mutableStateOf("") }
    var totalLessonsText by remember { mutableStateOf("4") }
    var isPaid by remember { mutableStateOf(true) }
    var showStudentMenu by remember { mutableStateOf(false) }
    var showTariffMenu by remember { mutableStateOf(false) }

    val selectedStudent = students.firstOrNull { it.id == selectedStudentId }
    val selectedTariff = packageTariffs.firstOrNull { it.id == selectedTariffId }

    LaunchedEffect(selectedTariffId) {
        selectedTariff?.let {
            amountText = it.amount.toString()
            totalLessonsText = it.packageLessons.toString()
        }
    }

    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val parsedLessons = totalLessonsText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.purchase_package)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    OutlinedButton(onClick = { showStudentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.student_label, selectedStudent?.name ?: stringResource(R.string.select_student)))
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
                Box {
                    OutlinedButton(onClick = { showTariffMenu = true }, enabled = packageTariffs.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                R.string.tariff_label,
                                selectedTariff?.name
                                    ?: stringResource(if (packageTariffs.isEmpty()) R.string.no_tariffs_available else R.string.select_tariff)
                            )
                        )
                    }
                    DropdownMenu(expanded = showTariffMenu, onDismissRequest = { showTariffMenu = false }) {
                        packageTariffs.forEach { tariff ->
                            DropdownMenuItem(
                                text = { Text(tariff.getLabel()) },
                                onClick = { selectedTariffId = tariff.id; showTariffMenu = false }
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
                    value = totalLessonsText,
                    onValueChange = { totalLessonsText = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.lessons_in_package)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                enabled = selectedStudentId != 0L && selectedTariffId != 0L && parsedAmount != null && parsedAmount > 0 && parsedLessons > 0,
                onClick = {
                    onSave(
                        StudentPackage(
                            studentId = selectedStudentId,
                            familyId = selectedStudent?.familyId,
                            tariffId = selectedTariffId,
                            totalLessons = parsedLessons,
                            usedLessons = 0,
                            totalPaid = parsedAmount ?: 0.0,
                            epochDay = LocalDate.now().toEpochDay(),
                            active = true,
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

@Composable
private fun DebitDialog(
    students: List<Student>,
    onDismiss: () -> Unit,
    onSave: (StudentDebit) -> Unit
) {
    var selectedStudentId by remember { mutableStateOf(students.firstOrNull()?.id ?: 0L) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showStudentMenu by remember { mutableStateOf(false) }

    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val selectedStudentName = students.firstOrNull { it.id == selectedStudentId }?.name ?: stringResource(R.string.select_student)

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
                            note = note.trim(),
                            paid = false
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

@Composable
private fun UnifiedPaymentDialog(
    students: List<Student>,
    onDismiss: () -> Unit,
    onSaveAdvance: (AdvancePayment) -> Unit,
    onSaveAdHoc: (StudentDebit) -> Unit
) {
    var selectedStudentId by remember { mutableStateOf(students.firstOrNull()?.id ?: 0L) }
    var isAdvanceCredit by remember { mutableStateOf(true) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var isPaid by remember { mutableStateOf(true) }
    var showStudentMenu by remember { mutableStateOf(false) }

    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val selectedStudentName = students.firstOrNull { it.id == selectedStudentId }?.name ?: stringResource(R.string.select_student)
    val chargeName = stringResource(R.string.adhoc_charge)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.record_payment)) },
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

                Text(stringResource(R.string.payment_type), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isAdvanceCredit,
                        onClick = { isAdvanceCredit = true },
                        label = { Text(stringResource(R.string.advance_credit)) }
                    )
                    FilterChip(
                        selected = !isAdvanceCredit,
                        onClick = { isAdvanceCredit = false },
                        label = { Text(stringResource(R.string.adhoc_charge)) }
                    )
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

                if (!isAdvanceCredit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
                        Text(stringResource(R.string.mark_paid_immediately))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedStudentId != 0L && parsedAmount != null && parsedAmount > 0,
                onClick = {
                    val amt = parsedAmount ?: 0.0
                    if (isAdvanceCredit) {
                        onSaveAdvance(
                            AdvancePayment(
                                studentId = selectedStudentId,
                                amount = amt,
                                epochDay = LocalDate.now().toEpochDay(),
                                note = note.trim()
                            )
                        )
                    } else {
                        // A one-off charge is money owed, not a lesson that took place.
                        onSaveAdHoc(
                            StudentDebit(
                                studentId = selectedStudentId,
                                amount = amt,
                                epochDay = LocalDate.now().toEpochDay(),
                                note = note.trim().ifBlank { chargeName },
                                paid = isPaid
                            )
                        )
                    }
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
