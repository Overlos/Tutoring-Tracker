package com.example.tutoringtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.canCover
import com.example.tutoringtracker.data.computeAmount
import com.example.tutoringtracker.data.creditsLeft
import com.example.tutoringtracker.data.endDateTime
import com.example.tutoringtracker.data.formatCredits
import com.example.tutoringtracker.data.formatCurrency
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import com.example.tutoringtracker.data.remaining
import java.time.LocalDateTime

/** How a held lesson is paid for when a package still has lessons. */
private enum class PayBy { PACKAGE, MONEY, NOT_YET }

/** What the person decided in the lesson panel. */
data class LessonEdit(
    val status: LessonStatus,
    val rate: Double,
    val type: RateType,
    val tariffId: Long?,
    val paid: Boolean,
    val payEntirePackage: Boolean,
    val received: Double?,
    val credits: Double,
    val notes: String,
    /** Take the lesson off this package (null = no package chosen). */
    val packageId: Long?
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LessonSheet(
    lesson: Lesson,
    studentName: String,
    tariffs: List<Tariff>,
    /** Every package of this student or of the family. */
    packages: List<StudentPackage>,
    onDismiss: () -> Unit,
    onSave: (LessonEdit) -> Unit,
    onDelete: () -> Unit,
    onSaveTariff: (Tariff, (Long) -> Unit) -> Unit,
    onRemoveFromPackage: () -> Unit,
    onMarkPackagePaid: (StudentPackage) -> Unit,
    onMove: () -> Unit,
    onMakeup: () -> Unit
) {
    var credits by remember(lesson.id, lesson.credits) { mutableStateOf(lesson.credits) }
    var notes by remember(lesson.id) { mutableStateOf(lesson.notes) }
    var showNotes by remember(lesson.id) { mutableStateOf(lesson.notes.isNotBlank()) }
    // The state is rebuilt when the lesson moves in or out of a package while the panel is open.
    var mode by remember(lesson.id, lesson.packageId) {
        mutableStateOf(
            if (lesson.status == LessonStatus.SCHEDULED && lesson.endDateTime().isBefore(LocalDateTime.now()))
                LessonStatus.DONE else lesson.status
        )
    }
    val isSkipped = mode == LessonStatus.SKIPPED
    var tariffId by remember(lesson.id, lesson.packageId) { mutableStateOf(lesson.tariffId) }
    var isCustom by remember(lesson.id, lesson.packageId) { mutableStateOf(lesson.tariffId == null) }
    var customRateText by remember(lesson.id, lesson.packageId) {
        mutableStateOf((if (lesson.rateType == RateType.PACKAGE) lesson.amountDue else lesson.rateAmount).toString())
    }
    var customRateType by remember(lesson.id, lesson.packageId) {
        mutableStateOf(if (lesson.rateType == RateType.PACKAGE) RateType.PER_LESSON else lesson.rateType)
    }
    var isPaid by remember(lesson.id, lesson.packageId) { mutableStateOf(lesson.paid) }
    var pickedPayBy by remember(lesson.id, lesson.packageId) { mutableStateOf<PayBy?>(null) }
    var pickedPackage by remember(lesson.id) { mutableStateOf<Long?>(null) }
    var buyNewPackage by remember(lesson.id) { mutableStateOf(false) }
    var receivedAmountText by remember(lesson.id) { mutableStateOf("") }
    var menu by remember(lesson.id) { mutableStateOf(false) }
    var showDeleteConfirm by remember(lesson.id) { mutableStateOf(false) }
    var showNewTariffDialog by remember(lesson.id) { mutableStateOf(false) }

    val selectedTariff = tariffs.firstOrNull { it.id == tariffId }
    val useCustomRate = isCustom || selectedTariff == null
    // An untouched price stays exactly as billed, even if the tariff was changed or deleted since. A deleted
    // tariff leaves the lesson on "custom": saving it untouched must not turn a package lesson into a cash one.
    val keepsPrice = if (useCustomRate) {
        // No tariff, or one that no longer exists (deleting a tariff leaves its id on the lessons).
        tariffs.none { it.id == lesson.tariffId } &&
            customRateText == (if (lesson.rateType == RateType.PACKAGE) lesson.amountDue else lesson.rateAmount).toString() &&
            customRateType == (if (lesson.rateType == RateType.PACKAGE) RateType.PER_LESSON else lesson.rateType)
    } else {
        tariffId == lesson.tariffId
    }
    val customAmount = customRateText.replace(',', '.').toDoubleOrNull()
    val rateAmount = when {
        keepsPrice -> lesson.rateAmount
        useCustomRate -> customAmount ?: 0.0
        else -> selectedTariff!!.amount
    }
    val rateType = when {
        keepsPrice -> lesson.rateType
        useCustomRate -> customRateType
        else -> selectedTariff!!.type
    }
    val validAmount = isSkipped || keepsPrice || !useCustomRate || (customAmount != null && customAmount >= 0)
    // Same formula as the repository (it uses the tariff's own lesson count for packages), so the shown total is what gets saved.
    val totalAmount = when {
        isSkipped -> 0.0
        keepsPrice && lesson.status != LessonStatus.SKIPPED -> lesson.amountDue
        else -> computeAmount(rateAmount, rateType, lesson.durationMinutes, selectedTariff?.packageLessons ?: 4)
    }

    // ---- who pays ----
    val covered = lesson.packageId != null
    val coveringPackage = packages.firstOrNull { it.id == lesson.packageId }
    val isPackagePrice = rateType == RateType.PACKAGE || selectedTariff?.type == RateType.PACKAGE
    val hasMoney = !covered && (lesson.amountPaid > 0.0 || lesson.paid)
    val withRoom = if (covered || hasMoney) emptyList() else packages
        .filter { it.canCover(lesson.epochDay) && it.creditsLeft >= credits }
        .sortedWith(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
    val source = withRoom.firstOrNull { it.id == pickedPackage } ?: withRoom.firstOrNull()
    // Such a lesson is taken off the package by itself as soon as it is marked held.
    val takenAutomatically = source != null && !useCustomRate && lesson.epochDay >= source.epochDay
    val payChoices = when {
        source == null -> emptyList()
        takenAutomatically && isPackagePrice -> listOf(PayBy.PACKAGE)
        takenAutomatically -> listOf(PayBy.PACKAGE, PayBy.MONEY)
        else -> listOf(PayBy.PACKAGE, PayBy.MONEY, PayBy.NOT_YET)
    }
    // A lesson with its own price, or older than the package, is not moved onto it without asking.
    val payBy = pickedPayBy?.takeIf { it in payChoices }
        ?: if (takenAutomatically) PayBy.PACKAGE else PayBy.NOT_YET

    val fromPackage = mode == LessonStatus.DONE && source != null && payBy == PayBy.PACKAGE
    val paidNow = when {
        mode != LessonStatus.DONE -> false
        covered -> lesson.paid
        source != null -> payBy == PayBy.MONEY
        else -> isPaid
    }
    val received = receivedAmountText.replace(',', '.').toDoubleOrNull()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = studentName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${formatDateLabel(lesson.epochDay)} · ${formatTime(lesson.startMinutes)}–${formatTime(lesson.startMinutes + lesson.durationMinutes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // A held lesson has already happened, so it cannot be moved.
                if (lesson.status != LessonStatus.DONE) {
                    OutlinedButton(onClick = onMove) { Text(stringResource(R.string.reschedule_lesson)) }
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.pk_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_lesson), color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; showDeleteConfirm = true }
                        )
                    }
                }
            }
            if (lesson.status == LessonStatus.SKIPPED) {
                FilledTonalButton(onClick = onMakeup, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.makeup_lesson))
                }
            }

            Segments(
                options = listOf(LessonStatus.DONE, LessonStatus.SCHEDULED, LessonStatus.SKIPPED),
                selected = mode,
                label = {
                    stringResource(
                        when (it) {
                            LessonStatus.DONE -> R.string.lesson_held
                            LessonStatus.SCHEDULED -> R.string.status_planned
                            LessonStatus.SKIPPED -> R.string.skipped
                        }
                    )
                },
                onSelect = { mode = it }
            )

            if (!isSkipped) {
                if (packages.isNotEmpty() || isPackagePrice || credits != 1.0) {
                    CreditsChooser(credits = credits, onChange = { credits = it })
                }

                if (covered) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = stringResource(R.string.lesson_from_package), style = MaterialTheme.typography.titleSmall)
                            if (coveringPackage != null) {
                                Text(
                                    text = packageLine(coveringPackage, tariffs),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (!coveringPackage.paid) {
                                    Text(
                                        text = stringResource(R.string.pk_to_pay, formatCurrency(coveringPackage.remaining())),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Button(onClick = { onMarkPackagePaid(coveringPackage) }) {
                                        Text(stringResource(R.string.pk_mark_paid, formatCurrency(coveringPackage.remaining())))
                                    }
                                }
                            }
                            TextButton(
                                onClick = onRemoveFromPackage,
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) { Text(stringResource(R.string.pk_take_out)) }
                        }
                    }
                } else {
                    Text(text = stringResource(R.string.price_label), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tariffs.forEach { tariff ->
                            FilterChip(
                                selected = !useCustomRate && tariffId == tariff.id,
                                onClick = { isCustom = false; tariffId = tariff.id },
                                label = { Text(tariff.getLabel()) }
                            )
                        }
                        FilterChip(selected = useCustomRate, onClick = { isCustom = true }, label = { Text(stringResource(R.string.custom)) })
                    }
                    if (useCustomRate) {
                        OutlinedTextField(
                            value = customRateText,
                            onValueChange = { customRateText = it },
                            label = { Text(stringResource(R.string.amount_eur)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = customRateType == RateType.PER_HOUR,
                                onClick = { customRateType = RateType.PER_HOUR },
                                label = { Text(stringResource(R.string.per_hour)) }
                            )
                            FilterChip(
                                selected = customRateType == RateType.PER_LESSON,
                                onClick = { customRateType = RateType.PER_LESSON },
                                label = { Text(stringResource(R.string.per_lesson)) }
                            )
                            TextButton(onClick = { showNewTariffDialog = true }) {
                                Text(stringResource(R.string.save_as_tariff))
                            }
                        }
                    }
                }

                // Only a held lesson can be paid.
                if (mode == LessonStatus.DONE && !covered) {
                    Text(text = stringResource(R.string.payment_label), style = MaterialTheme.typography.labelLarge)
                    if (source != null) {
                        if (payChoices.size > 1) {
                            Segments(
                                options = payChoices,
                                selected = payBy,
                                label = {
                                    stringResource(
                                        when (it) {
                                            PayBy.PACKAGE -> R.string.pay_from_package
                                            PayBy.MONEY -> R.string.paid
                                            PayBy.NOT_YET -> R.string.not_paid
                                        }
                                    )
                                },
                                onSelect = { pickedPayBy = it }
                            )
                        }
                        if (payBy == PayBy.PACKAGE) {
                            if (withRoom.size > 1) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    withRoom.forEach { pkg ->
                                        FilterChip(
                                            selected = pkg.id == source.id,
                                            onClick = { pickedPackage = pkg.id },
                                            label = { Text(packageLine(pkg, tariffs)) }
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.pay_will_take, packageLine(source, tariffs)),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        Segments(
                            options = listOf(true, false),
                            selected = isPaid,
                            label = { stringResource(if (it) R.string.paid else R.string.not_paid) },
                            onSelect = { isPaid = it }
                        )
                        if (isPaid && isPackagePrice && !hasMoney) {
                            val size = selectedTariff?.packageLessons ?: 4
                            Text(text = stringResource(R.string.pay_what), style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !buyNewPackage,
                                    onClick = { buyNewPackage = false },
                                    label = { Text(stringResource(R.string.pay_this_lesson, formatCurrency(totalAmount))) }
                                )
                                FilterChip(
                                    selected = buyNewPackage,
                                    onClick = { buyNewPackage = true },
                                    label = { Text(stringResource(R.string.pay_new_package, size, formatCurrency(rateAmount))) }
                                )
                            }
                        }
                    }
                    if (paidNow && !isPackagePrice) {
                        OutlinedTextField(
                            value = receivedAmountText,
                            onValueChange = { receivedAmountText = it },
                            label = { Text(stringResource(R.string.received_amount)) },
                            placeholder = { Text(formatCurrency(totalAmount)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (!lesson.paid && lesson.amountPaid > 0.0) {
                    Text(
                        text = stringResource(R.string.status_partial, formatCurrency(lesson.remaining())),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (showNotes) {
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.lesson_notes)) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                TextButton(onClick = { showNotes = true }) { Text(stringResource(R.string.add_note)) }
            }

            val saveLabel = when {
                isSkipped -> stringResource(R.string.save)
                covered || fromPackage -> stringResource(R.string.save_from_package)
                mode != LessonStatus.DONE -> stringResource(R.string.save_amount, formatCurrency(totalAmount))
                paidNow -> stringResource(R.string.save_paid, formatCurrency(received ?: totalAmount))
                else -> stringResource(R.string.save_to_pay, formatCurrency(totalAmount))
            }
            Button(
                enabled = validAmount,
                onClick = {
                    onSave(
                        LessonEdit(
                            status = mode,
                            rate = rateAmount,
                            type = rateType,
                            tariffId = if (keepsPrice) lesson.tariffId else if (useCustomRate) null else tariffId,
                            paid = paidNow,
                            payEntirePackage = paidNow && source == null && isPackagePrice && !hasMoney && buyNewPackage,
                            received = if (paidNow) received else null,
                            credits = credits,
                            notes = notes.trim(),
                            packageId = if (fromPackage) source?.id else null
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(saveLabel) }
        }
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_lesson),
            confirmLabel = stringResource(R.string.delete_lesson),
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showNewTariffDialog) {
        TariffDialog(
            initialAmount = rateAmount,
            initialRateType = customRateType,
            onDismiss = { showNewTariffDialog = false },
            onSave = { newTariff ->
                onSaveTariff(newTariff) { newId ->
                    tariffId = newId
                    isCustom = false
                }
                showNewTariffDialog = false
            }
        )
    }
}

/** "Package Standard · 2 of 4 used" */
@Composable
private fun packageLine(pkg: StudentPackage, tariffs: List<Tariff>): String {
    val name = tariffs.firstOrNull { it.id == pkg.tariffId }?.name ?: stringResource(R.string.package_title)
    return stringResource(R.string.package_line, name, formatCredits(pkg.usedCredits), pkg.totalLessons)
}

/** A row of exclusive choices, all visible at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Segments(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
            ) { Text(text = label(option), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
