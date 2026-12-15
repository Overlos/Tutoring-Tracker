package com.example.tutoringtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.PackageOffer
import com.example.tutoringtracker.data.PackageOffers
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.creditsLeft
import com.example.tutoringtracker.data.fittingLessons
import com.example.tutoringtracker.data.formatCredits
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import com.example.tutoringtracker.data.hasRoom
import com.example.tutoringtracker.data.lessonsToTakeOff
import com.example.tutoringtracker.data.queuedPackageIds
import com.example.tutoringtracker.data.remaining
import java.time.LocalDate
import java.time.LocalDateTime

private val PaidGreen = Color(0xFF2E7D32)

/** What can be sold next, from the live data. */
@Composable
fun packageOffers(viewModel: MainViewModel): List<PackageOffer> {
    val students by viewModel.students.collectAsState()
    val families by viewModel.families.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val packages by viewModel.studentPackages.collectAsState()
    val lessons by viewModel.allLessons.collectAsState()
    return PackageOffers.compute(
        students, families, tariffs, packages, lessons, LocalDate.now().toEpochDay(), LocalDateTime.now()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackagesScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val students by viewModel.students.collectAsState()
    val families by viewModel.families.collectAsState()
    val packages by viewModel.studentPackages.collectAsState()
    val offers = packageOffers(viewModel)

    // Null = no sale open; a sale opened from an offer starts with its student and package filled in.
    var selling by remember { mutableStateOf(false) }
    var sellingFor by remember { mutableStateOf<Long?>(null) }
    var showFinished by rememberSaveable { mutableStateOf(false) }

    val today = LocalDate.now().toEpochDay()
    val studentsMap = students.associateBy { it.id }
    val queued = queuedPackageIds(packages, studentsMap, today)
    val inUse = packages.filter { it.hasRoom(today) }.sortedWith(compareBy({ it.id in queued }, { it.epochDay }, { it.id }))
    val toPay = packages.filter { !it.hasRoom(today) && !it.paid }.sortedBy { it.epochDay }
    val finished = packages.filter { !it.hasRoom(today) && it.paid }.sortedByDescending { it.epochDay }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pk_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "help") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.pk_help),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { sellingFor = null; selling = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pk_sell))
                    }
                }
            }

            if (offers.isNotEmpty()) {
                item(key = "offers-title") { SectionTitle(stringResource(R.string.pk_section_offers)) }
                items(offers, key = { "offer_${it.key}" }) { offer ->
                    val name = offer.key.takeIf { it.startsWith("f") }
                        ?.let { key -> families.firstOrNull { "f${it.id}" == key }?.name }
                        ?.let { stringResource(R.string.family_label, it) }
                        ?: studentsMap[offer.studentId]?.name ?: "?"
                    OfferCard(name, offer) { sellingFor = offer.studentId; selling = true }
                }
            }

            if (inUse.isNotEmpty()) {
                item(key = "in-use-title") { SectionTitle(stringResource(R.string.pk_section_in_use)) }
                items(inUse, key = { "use_${it.id}" }) { pkg -> PackageCard(viewModel, pkg, isQueued = pkg.id in queued) }
            }
            if (toPay.isNotEmpty()) {
                item(key = "to-pay-title") { SectionTitle(stringResource(R.string.pk_section_owed)) }
                items(toPay, key = { "owed_${it.id}" }) { pkg -> PackageCard(viewModel, pkg, isQueued = false) }
            }
            if (finished.isNotEmpty()) {
                item(key = "finished-title") {
                    TextButton(onClick = { showFinished = !showFinished }) {
                        Text(stringResource(R.string.pk_section_finished, finished.size))
                    }
                }
                if (showFinished) {
                    items(finished, key = { "done_${it.id}" }) { pkg -> PackageCard(viewModel, pkg, isQueued = false) }
                }
            }
            if (packages.isEmpty()) {
                item(key = "empty") {
                    Text(text = stringResource(R.string.pk_empty), color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    if (selling) {
        PackageSaleDialog(viewModel, initialStudentId = sellingFor, onDismiss = { selling = false })
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun OfferCard(payerName: String, offer: PackageOffer, onSell: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(R.string.pk_offer_title, payerName), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(
                    if (offer.fromCycle) R.string.pk_offer_cycle else R.string.pk_offer_again,
                    offer.tariff.name, offer.tariff.packageLessons, formatCurrency(offer.tariff.amount)
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            if (offer.waiting.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.pk_offer_waiting, offer.waiting.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onSell) { Text(stringResource(R.string.pk_sell)) }
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/** One package: who it is for, how much is used, whether it is paid, and what can be done with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackageCard(viewModel: MainViewModel, pkg: StudentPackage, isQueued: Boolean) {
    val students by viewModel.students.collectAsState()
    val families by viewModel.families.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val lessons by viewModel.allLessons.collectAsState()

    var menu by remember { mutableStateOf(false) }
    var showLessons by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var takeOut by remember { mutableStateOf<Lesson?>(null) }

    val today = LocalDate.now().toEpochDay()
    val studentsMap = students.associateBy { it.id }
    val owner = pkg.familyId?.let { id -> stringResource(R.string.family_label, families.firstOrNull { it.id == id }?.name ?: "?") }
        ?: studentsMap[pkg.studentId]?.name ?: "?"
    val tariffName = tariffs.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
    val used = lessons.filter { it.packageId == pkg.id }.sortedByDescending { it.epochDay }
    val closed = pkg.invalidFromEpochDay != null
    val hasRoom = pkg.hasRoom(today)

    val state = when {
        closed && !hasRoom -> R.string.pk_state_closed
        !hasRoom -> R.string.pk_state_used_up
        isQueued -> R.string.pk_state_next
        else -> R.string.pk_state_in_use
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = owner, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.join_dot, tariffName, stringResource(R.string.pk_sold_on, formatDateLabel(pkg.epochDay), formatCurrency(pkg.totalPaid))),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.pk_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        // A used-up package has nothing left to stop.
                        if (pkg.creditsLeft > 0.0 || closed) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (closed) R.string.pk_reopen else R.string.pk_stop)) },
                                onClick = { menu = false; viewModel.setPackageInvalid(pkg, !closed) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            onClick = { menu = false; confirmDelete = true }
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { if (pkg.totalLessons > 0) (pkg.usedCredits / pkg.totalLessons).toFloat().coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(8.dp)
            )
            Text(
                text = stringResource(
                    R.string.pk_used, formatCredits(pkg.usedCredits), pkg.totalLessons, formatCredits(pkg.creditsLeft)
                ),
                style = MaterialTheme.typography.bodyMedium
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Badge(stringResource(state), if (hasRoom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                val left = pkg.remaining()
                when {
                    pkg.paid -> Badge(stringResource(R.string.pk_paid), PaidGreen)
                    left < pkg.totalPaid -> Badge(
                        stringResource(R.string.pk_part_paid, formatCurrency(pkg.totalPaid - left), formatCurrency(left)),
                        MaterialTheme.colorScheme.error
                    )
                    else -> Badge(stringResource(R.string.pk_to_pay, formatCurrency(left)), MaterialTheme.colorScheme.error)
                }
            }
            if (isQueued) {
                Text(
                    text = stringResource(R.string.pk_next_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!pkg.paid) {
                    Button(onClick = { viewModel.markPackagePaid(pkg) }) {
                        Text(stringResource(R.string.pk_mark_paid, formatCurrency(pkg.remaining())))
                    }
                }
                if (pkg.creditsLeft > 0.0) {
                    OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.pk_use_lesson)) }
                }
            }

            if (used.isNotEmpty()) {
                TextButton(onClick = { showLessons = !showLessons }) {
                    Text(stringResource(R.string.pk_show_lessons, used.size))
                }
                if (showLessons) {
                    used.forEach { lesson ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val who = if (pkg.familyId != null) " · ${studentsMap[lesson.studentId]?.name.orEmpty()}" else ""
                            Text(
                                text = "${formatDateLabel(lesson.epochDay)} · ${formatTime(lesson.startMinutes)}$who",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { takeOut = lesson }) { Text(stringResource(R.string.pk_take_out)) }
                        }
                    }
                }
            }
        }
    }

    if (picking) {
        val candidates = lessonsToTakeOff(pkg, studentsMap, lessons, LocalDateTime.now())
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.pk_use_lesson)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (candidates.isEmpty()) Text(stringResource(R.string.pk_no_candidates))
                    candidates.forEach { lesson ->
                        OutlinedButton(
                            onClick = {
                                viewModel.assignLessonToPackage(lesson.id, pkg.id)
                                picking = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val who = if (pkg.familyId != null) " · ${studentsMap[lesson.studentId]?.name.orEmpty()}" else ""
                            Text("${formatDateLabel(lesson.epochDay)} · ${formatTime(lesson.startMinutes)}$who")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.close)) } }
        )
    }

    takeOut?.let { lesson ->
        ConfirmDialog(
            message = stringResource(R.string.pk_take_out_confirm),
            confirmLabel = stringResource(R.string.pk_take_out),
            onConfirm = { viewModel.assignLessonToPackage(lesson.id, null) },
            onDismiss = { takeOut = null }
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_package),
            onConfirm = { viewModel.deletePackage(pkg) },
            onDismiss = { confirmDelete = false }
        )
    }
}

/** Selling a package: who, which one, and whether the money has been received. */
@Composable
fun PackageSaleDialog(viewModel: MainViewModel, initialStudentId: Long?, onDismiss: () -> Unit) {
    val students by viewModel.students.collectAsState()
    val tariffs by viewModel.tariffs.collectAsState()
    val offers = packageOffers(viewModel)

    val sellable = students.filterNot { it.archived }
    val packageTariffs = tariffs.filter { it.type == RateType.PACKAGE }

    var pickedStudent by remember { mutableStateOf(initialStudentId) }
    val student = sellable.firstOrNull { it.id == pickedStudent } ?: sellable.firstOrNull()
    val offer = student?.let { s -> offers.firstOrNull { it.key == (s.familyId?.let { f -> "f$f" } ?: "s${s.id}") } }

    var pickedTariff by remember(student?.id) { mutableStateOf<Long?>(null) }
    val tariff = packageTariffs.firstOrNull { it.id == pickedTariff }
        ?: packageTariffs.firstOrNull { it.id == offer?.tariff?.id }
        ?: packageTariffs.firstOrNull()

    var priceText by remember(tariff?.id) { mutableStateOf(tariff?.amount?.toString().orEmpty()) }
    var lessonsText by remember(tariff?.id) { mutableStateOf(tariff?.packageLessons?.toString().orEmpty()) }
    // No default on purpose: income is only recorded when the person says the money is there.
    var paid by remember { mutableStateOf<Boolean?>(null) }
    var includeWaiting by remember(student?.id) { mutableStateOf(true) }
    var studentMenu by remember { mutableStateOf(false) }
    var tariffMenu by remember { mutableStateOf(false) }

    val price = priceText.replace(',', '.').toDoubleOrNull()
    val size = lessonsText.toIntOrNull() ?: 0
    val waiting = fittingLessons(offer?.waiting.orEmpty(), size)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pk_sell)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (packageTariffs.isEmpty()) {
                    Text(stringResource(R.string.pk_no_tariffs), color = MaterialTheme.colorScheme.error)
                }
                Box {
                    OutlinedButton(onClick = { studentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.student_label, student?.name ?: stringResource(R.string.select_student)))
                    }
                    DropdownMenu(expanded = studentMenu, onDismissRequest = { studentMenu = false }) {
                        sellable.forEach { s ->
                            DropdownMenuItem(text = { Text(s.name) }, onClick = { pickedStudent = s.id; studentMenu = false })
                        }
                    }
                }
                Box {
                    OutlinedButton(
                        onClick = { tariffMenu = true },
                        enabled = packageTariffs.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.pk_type, tariff?.name ?: stringResource(R.string.no_tariffs_available)))
                    }
                    DropdownMenu(expanded = tariffMenu, onDismissRequest = { tariffMenu = false }) {
                        packageTariffs.forEach { t ->
                            DropdownMenuItem(text = { Text(t.getLabel()) }, onClick = { pickedTariff = t.id; tariffMenu = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text(stringResource(R.string.pk_price)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lessonsText,
                        onValueChange = { lessonsText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.pk_lessons)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(text = stringResource(R.string.pk_payment_question), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = paid == true, onClick = { paid = true }, label = { Text(stringResource(R.string.pk_paid_now)) })
                    FilterChip(selected = paid == false, onClick = { paid = false }, label = { Text(stringResource(R.string.pk_pay_later)) })
                }
                if (paid != null && price != null) {
                    Text(
                        text = stringResource(
                            if (paid == true) R.string.pk_summary_paid else R.string.pk_summary_later, formatCurrency(price)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (waiting.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeWaiting, onCheckedChange = { includeWaiting = it })
                        Text(
                            text = stringResource(R.string.pk_include, waiting.joinToString(", ") { formatDateLabel(it.epochDay) }),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = student != null && tariff != null && price != null && price > 0 && size > 0 && paid != null,
                onClick = {
                    val start = if (includeWaiting) waiting.firstOrNull()?.epochDay else null
                    viewModel.sellPackage(
                        StudentPackage(
                            studentId = student!!.id,
                            familyId = student.familyId,
                            tariffId = tariff!!.id,
                            totalLessons = size,
                            totalPaid = price!!,
                            epochDay = start ?: LocalDate.now().toEpochDay(),
                            paid = paid == true
                        )
                    )
                    onDismiss()
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
