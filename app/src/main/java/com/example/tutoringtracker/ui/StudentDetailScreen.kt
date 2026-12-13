package com.example.tutoringtracker.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.BalanceCalculator
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.canCover
import com.example.tutoringtracker.data.creditsLeft
import com.example.tutoringtracker.data.endDateTime
import com.example.tutoringtracker.data.formatCredits
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import com.example.tutoringtracker.data.remaining
import com.example.tutoringtracker.data.startDateTime
import com.example.tutoringtracker.data.whatsappNumber
import java.time.LocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDetailScreen(
    viewModel: MainViewModel,
    studentId: Long,
    onEdit: () -> Unit,
    onBack: () -> Unit
) {
    val allStudents by viewModel.students.collectAsState()
    val tariffList by viewModel.tariffs.collectAsState()
    val allPackages by viewModel.studentPackages.collectAsState()
    val allLessons by viewModel.allLessons.collectAsState()
    val allPayments by viewModel.payments.collectAsState()
    val families by viewModel.families.collectAsState()
    val unpaidLessons by viewModel.unpaid.collectAsState()
    val debits by viewModel.studentDebits.collectAsState()
    val advances by viewModel.advancePayments.collectAsState()

    val activeStudent = allStudents.firstOrNull { it.id == studentId } ?: return

    var packageToDelete by remember { mutableStateOf<StudentPackage?>(null) }
    var showShareMenu by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val res = context.resources

    val familyId = activeStudent.familyId
    val familyStudentIds = if (familyId != null) {
        allStudents.filter { it.familyId == familyId }.map { it.id }.toSet()
    } else {
        setOf(activeStudent.id)
    }
    val studentNames = allStudents.associate { it.id to it.name }

    // Everything below is derived from live flows: nothing to reload by hand when a lesson changes.
    val lessons = allLessons.filter { it.studentId in familyStudentIds }.sortedBy { it.startDateTime() }
    val ownLessons = lessons.filter { it.studentId == studentId }
    // Payments of the whole family: siblings pay together, and a shared package is logged on whoever bought it.
    val payments = allPayments.filter { it.studentId in familyStudentIds }

    val now = LocalDateTime.now()
    fun isUpcoming(lesson: Lesson) = lesson.status == LessonStatus.SCHEDULED && !lesson.endDateTime().isBefore(now)

    val heldCount = ownLessons.count { it.status == LessonStatus.DONE }

    // Packages of this student, or shared by the family; the ones that still have credit come first.
    val sortedPackages = allPackages
        .filter { it.studentId == studentId || (familyId != null && it.familyId == familyId) }
        .sortedWith(compareByDescending<StudentPackage> { it.active }.thenByDescending { it.epochDay }.thenByDescending { it.id })

    // A student (or a family) with a package that still has credit: its lessons are paid by the package,
    // so a list of "upcoming lessons" would only be misleading. It is shown only when no package is in use.
    val hasActivePackage = sortedPackages.any { it.active && it.invalidFromEpochDay == null }

    // Package -> the lessons it REALLY paid for. This is the allocator's decision (Lesson.packageId),
    // not a guess: scheduled lessons never consume credit, so they can never belong to a package.
    val shownPackageIds = sortedPackages.map { it.id }.toSet()
    val lessonsOfPackage: Map<Long, List<Lesson>> = sortedPackages.associate { pkg ->
        pkg.id to lessons.filter { it.packageId == pkg.id }
    }

    val nextUpcomingLesson: Lesson? =
        if (hasActivePackage) null else ownLessons.filter { isUpcoming(it) }.minByOrNull { it.startDateTime() }

    // The student's other lessons that no package paid for: held, skipped, or ended and still to confirm.
    // Upcoming lessons are never listed here (they have their own "next lesson" card, when it applies).
    val individualHistory = ownLessons
        .filter { !isUpcoming(it) && (it.packageId == null || it.packageId !in shownPackageIds) }
        .sortedByDescending { it.startDateTime() }

    // What this payer (the student, or the whole family) still owes: who it is and the lines to send.
    fun statement(): Pair<String, List<String>> {
        val balance = BalanceCalculator.compute(
            students = allStudents,
            families = families,
            unpaidLessons = unpaidLessons,
            creditPaidLessons = allLessons.filter { it.creditApplied > 0.0 },
            debits = debits,
            packages = allPackages,
            advances = advances
        ).firstOrNull { it.key == BalanceCalculator.scopeKey(familyId, studentId) }
        val name = if (familyId != null) families.firstOrNull { it.id == familyId }?.name ?: activeStudent.name
        else activeStudent.name

        val lines = mutableListOf(res.getString(R.string.statement_header, name))
        balance?.unpaidLessons?.forEach {
            val who = if (familyStudentIds.size > 1) "${studentNames[it.studentId].orEmpty()} · " else ""
            lines.add(res.getString(R.string.statement_line, who + formatDateLabel(it.epochDay), formatCurrency(it.remaining())))
        }
        balance?.unpaidPackages?.forEach {
            lines.add(res.getString(R.string.statement_package, it.totalLessons, formatCurrency(it.remaining())))
        }
        balance?.debits?.forEach {
            val label = it.note.ifBlank { res.getString(R.string.manual_debit) }
            lines.add(res.getString(R.string.statement_line, label, formatCurrency(it.remaining())))
        }
        val credit = balance?.credit ?: 0.0
        if (credit > 0.0) lines.add(res.getString(R.string.advance_credit_balance, formatCurrency(credit)))
        lines.add(res.getString(R.string.statement_total, formatCurrency(balance?.net ?: 0.0)))
        return name to lines
    }

    fun sendWhatsApp() {
        val text = statement().second.joinToString("\n")
        val link = "https://wa.me/${whatsappNumber(activeStudent.phone)}?text=${Uri.encode(text)}"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (_: Exception) {
            Toast.makeText(context, R.string.whatsapp_missing, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = activeStudent.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showShareMenu = true }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.share_statement))
                        }
                        DropdownMenu(expanded = showShareMenu, onDismissRequest = { showShareMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_statement)) },
                                onClick = {
                                    showShareMenu = false
                                    val (name, lines) = statement()
                                    shareStatementPdf(context, name, lines)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.send_whatsapp)) },
                                onClick = {
                                    showShareMenu = false
                                    sendWhatsApp()
                                }
                            )
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_student))
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Next lesson: only for students whose lessons are not covered by a package.
            if (nextUpcomingLesson != null) {
                item(key = "next-upcoming-top") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.next_upcoming_lesson),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LessonRowItem(
                            lesson = nextUpcomingLesson,
                            studentNames = studentNames,
                            showStudentName = false,
                            packages = sortedPackages,
                            tariffs = tariffList,
                            viewModel = viewModel
                        )
                    }
                }
            }

            // Overview card
            item(key = "overview") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = stringResource(R.string.student_profile), style = MaterialTheme.typography.titleMedium)
                        if (activeStudent.phone.isNotBlank()) Text(text = stringResource(R.string.phone_label, activeStudent.phone), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (activeStudent.notes.isNotBlank()) Text(text = stringResource(R.string.notes_label, activeStudent.notes), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(text = stringResource(R.string.completed_lessons_label, heldCount), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Packages and the lessons they paid for (packages with credit left first)
            if (sortedPackages.isNotEmpty()) {
                item(key = "packages-header") {
                    Text(text = stringResource(R.string.purchased_packages_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                }
                items(sortedPackages, key = { "pkg_${it.id}" }) { pkg ->
                    val tariffName = tariffList.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
                    val lessonsCountStr = res.getQuantityString(R.plurals.lessons_count, pkg.totalLessons, pkg.totalLessons)
                    val usedLessonList = lessonsOfPackage[pkg.id].orEmpty()

                    val packageStudentsStr = if (pkg.familyId != null) {
                        allStudents.filter { it.familyId == pkg.familyId }.joinToString(", ") { it.name }
                    } else {
                        studentNames[pkg.studentId].orEmpty()
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.join_dot, tariffName, lessonsCountStr),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(text = formatCurrency(pkg.totalPaid), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                IconButton(onClick = { packageToDelete = pkg }) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            if (pkg.familyId != null) {
                                Text(text = stringResource(R.string.package_shared_family), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            if (packageStudentsStr.isNotBlank()) {
                                Text(text = stringResource(R.string.package_students, packageStudentsStr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                            val statusStr = when {
                                !pkg.active -> stringResource(R.string.package_exhausted)
                                pkg.invalidFromEpochDay != null -> stringResource(R.string.package_not_valid)
                                else -> stringResource(
                                    R.string.package_active, formatCredits(pkg.usedCredits), pkg.totalLessons,
                                    formatCredits(pkg.creditsLeft)
                                )
                            }
                            Text(text = stringResource(R.string.status_line, statusStr), style = MaterialTheme.typography.bodyMedium)
                            if (!pkg.paid) {
                                Text(text = stringResource(R.string.package_unpaid), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!pkg.paid) {
                                    OutlinedButton(onClick = { viewModel.markPackagePaid(pkg) }) {
                                        Text(stringResource(R.string.mark_paid))
                                    }
                                }
                                // A used-up package has nothing left to invalidate.
                                if (pkg.active || pkg.invalidFromEpochDay != null) {
                                    val valid = pkg.invalidFromEpochDay == null
                                    OutlinedButton(onClick = { viewModel.setPackageInvalid(pkg, valid) }) {
                                        Text(stringResource(if (valid) R.string.package_invalidate else R.string.package_reactivate))
                                    }
                                }
                            }

                            // Only the lessons that really used this package's credit - never upcoming ones.
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            if (usedLessonList.isEmpty()) {
                                Text(text = stringResource(R.string.no_lessons_in_package), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            } else {
                                Text(text = stringResource(R.string.lesson_dates_in_package), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                                usedLessonList.forEach { lesson ->
                                    LessonRowItem(
                                        lesson = lesson,
                                        studentNames = studentNames,
                                        showStudentName = familyStudentIds.size > 1,
                                        packages = sortedPackages,
                                        tariffs = tariffList,
                                        viewModel = viewModel
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Lessons that no package paid for: held / skipped history (the upcoming one is on top, when it applies)
            if (individualHistory.isNotEmpty()) {
                item(key = "individual-header") {
                    Text(
                        text = stringResource(if (sortedPackages.isEmpty()) R.string.lessons_history_title else R.string.individual_lessons_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(individualHistory, key = { "ind_${it.id}" }) { lesson ->
                    LessonRowItem(
                        lesson = lesson,
                        studentNames = studentNames,
                        showStudentName = false,
                        packages = sortedPackages,
                        tariffs = tariffList,
                        viewModel = viewModel
                    )
                }
            } else if (sortedPackages.isEmpty() && nextUpcomingLesson == null) {
                item(key = "lessons-empty") {
                    Text(text = stringResource(R.string.no_lessons), color = MaterialTheme.colorScheme.outline)
                }
            }

            // Payments made
            if (payments.isNotEmpty()) {
                item(key = "payments-header") {
                    Text(text = stringResource(R.string.payments_made), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                }
                items(payments, key = { "pay_${it.id}" }) { pay ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = pay.description, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val who = if (familyStudentIds.size > 1) "${studentNames[pay.studentId].orEmpty()} · " else ""
                                Text(text = who + formatDateLabel(pay.epochDay), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                            Text(text = formatCurrency(pay.amount), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    packageToDelete?.let { pkg ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_package),
            onConfirm = { viewModel.deletePackage(pkg) },
            onDismiss = { packageToDelete = null }
        )
    }
}

/** One lesson with its status line and a menu of quick actions. Updates arrive through the live lesson flow. */
@Composable
fun LessonRowItem(
    lesson: Lesson,
    studentNames: Map<Long, String>,
    showStudentName: Boolean,
    packages: List<StudentPackage>,
    tariffs: List<Tariff>,
    viewModel: MainViewModel
) {
    var showMenu by remember { mutableStateOf(false) }
    var showPackageSelector by remember { mutableStateOf(false) }
    val ended = lesson.endDateTime().isBefore(LocalDateTime.now())
    val isUpcoming = lesson.status == LessonStatus.SCHEDULED && !ended
    val needsConfirm = lesson.status == LessonStatus.SCHEDULED && ended
    val isHeld = lesson.status == LessonStatus.DONE
    val coveredByPackage = lesson.packageId != null

    val studentName = studentNames[lesson.studentId].orEmpty()
    val prefix = if (showStudentName && studentName.isNotBlank()) "$studentName · " else ""

    val statusText = when (lesson.status) {
        LessonStatus.SCHEDULED ->
            if (ended) stringResource(R.string.status_to_confirm)
            else stringResource(R.string.status_scheduled, formatCurrency(lesson.amountDue))
        LessonStatus.DONE -> when {
            coveredByPackage -> stringResource(R.string.covered_by_package)
            lesson.paid -> stringResource(R.string.status_paid, formatCurrency(lesson.amountDue))
            lesson.amountPaid > 0.0 -> stringResource(R.string.status_partial, formatCurrency(lesson.remaining()))
            else -> stringResource(R.string.status_not_paid, formatCurrency(lesson.amountDue))
        }
        LessonStatus.SKIPPED -> stringResource(R.string.status_skipped)
    }

    val cardColors = if (isUpcoming) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
    } else {
        CardDefaults.cardColors()
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = cardColors
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$prefix${formatDateLabel(lesson.epochDay)} · ${formatTime(lesson.startMinutes)}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lesson.notes.isNotBlank()) {
                    Text(
                        text = lesson.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isUpcoming) {
                    LessonBadge(
                        text = stringResource(R.string.badge_upcoming),
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary
                    )
                } else if (needsConfirm) {
                    LessonBadge(
                        text = stringResource(R.string.badge_to_confirm),
                        container = MaterialTheme.colorScheme.tertiary,
                        content = MaterialTheme.colorScheme.onTertiary
                    )
                }
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.lesson_actions))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.edit_lesson_details)) },
                        onClick = {
                            showMenu = false
                            viewModel.openLessonId.value = lesson.id
                        }
                    )
                    // Packages that can really pay this lesson: otherwise choosing one would do nothing.
                    val choices = packages.filter {
                        it.id != lesson.packageId && it.creditsLeft >= lesson.credits && it.canCover(lesson.epochDay)
                    }
                    if (isHeld || needsConfirm) {
                        if (coveredByPackage) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.remove_from_package)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.assignLessonToPackage(lesson.id, null)
                                }
                            )
                        }
                        if (choices.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.assign_to_package)) },
                                onClick = {
                                    showMenu = false
                                    showPackageSelector = true
                                }
                            )
                        }
                    }
                    // Paid / unpaid only make sense for a lesson that has taken place (or ended and is waiting
                    // to be confirmed) and that no package already pays for. They must never turn a lesson
                    // that has not happened yet into a held one.
                    val canSettle = (isHeld && !coveredByPackage) || needsConfirm
                    if (canSettle) {
                        if (!(isHeld && lesson.paid)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.mark_paid)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.closeLesson(lesson.id, LessonStatus.DONE, lesson.rateAmount, lesson.rateType, lesson.tariffId, true)
                                }
                            )
                        }
                        if (!(isHeld && !lesson.paid)) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.mark_unpaid)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.closeLesson(lesson.id, LessonStatus.DONE, lesson.rateAmount, lesson.rateType, lesson.tariffId, false)
                                }
                            )
                        }
                    }
                    if (lesson.status != LessonStatus.SCHEDULED) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.mark_scheduled)) },
                            onClick = {
                                showMenu = false
                                viewModel.closeLesson(lesson.id, LessonStatus.SCHEDULED, lesson.rateAmount, lesson.rateType, lesson.tariffId, false)
                            }
                        )
                    }
                    if (lesson.status != LessonStatus.SKIPPED) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.mark_skipped)) },
                            onClick = {
                                showMenu = false
                                viewModel.closeLesson(lesson.id, LessonStatus.SKIPPED, lesson.rateAmount, lesson.rateType, lesson.tariffId, false)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showPackageSelector) {
        PackageSelectorDialog(
            packages = packages.filter {
                it.id != lesson.packageId && it.creditsLeft >= lesson.credits && it.canCover(lesson.epochDay)
            },
            tariffs = tariffs,
            onDismiss = { showPackageSelector = false },
            onSelect = { pkgId ->
                viewModel.assignLessonToPackage(lesson.id, pkgId)
                showPackageSelector = false
            }
        )
    }
}

@Composable
private fun PackageSelectorDialog(
    packages: List<StudentPackage>,
    tariffs: List<Tariff>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_package)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                packages.forEach { pkg ->
                    val tariffName = tariffs.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
                    OutlinedButton(
                        onClick = { onSelect(pkg.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(text = "$tariffName · ${formatDateLabel(pkg.epochDay)}")
                            Text(
                                text = stringResource(R.string.package_status, formatCredits(pkg.usedCredits), pkg.totalLessons),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun LessonBadge(text: String, container: Color, content: Color) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
