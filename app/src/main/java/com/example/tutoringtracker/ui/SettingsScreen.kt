package com.example.tutoringtracker.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.AutoBackup
import com.example.tutoringtracker.data.formatDateLabel
import com.example.tutoringtracker.data.formatTime
import com.example.tutoringtracker.notif.MorningSummary

/** Name of the file proposed when exporting a backup (a file name, not UI text). */
private const val BACKUP_FILE_NAME = "tutoring_tracker_backup.db"

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    var showClearDataDialog by remember { mutableStateOf(false) }
    var backupFolder by remember { mutableStateOf(AutoBackup.folder(context)) }
    var lastBackupDay by remember { mutableStateOf(AutoBackup.lastDay(context)) }
    var lockEnabled by remember { mutableStateOf(AppLock.isEnabled(context)) }
    var morningEnabled by remember { mutableStateOf(MorningSummary.isEnabled(context)) }
    var morningMinutes by remember { mutableStateOf(MorningSummary.minutes(context)) }
    val timeOff by viewModel.teacherHolidays.collectAsState()
    val skipPublic by viewModel.skipPublicHolidays.collectAsState()
    var showTimeOffPicker by remember { mutableStateOf(false) }
    var showTimeOffList by remember { mutableStateOf(false) }

    fun setMorning(enabled: Boolean, minutes: Int) {
        morningEnabled = enabled
        morningMinutes = minutes
        MorningSummary.set(context, enabled, minutes)
    }

    fun toast(message: Int, long: Boolean = false) =
        Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    fun chooseFolder(folder: android.net.Uri?) {
        viewModel.chooseBackupFolder(folder) { success ->
            backupFolder = AutoBackup.folder(context)
            lastBackupDay = AutoBackup.lastDay(context)
            if (!success) toast(R.string.auto_backup_failed, long = true)
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            // Without this the permission ends when the app is closed and the daily copy would fail.
            context.contentResolver.takePersistableUriPermission(
                it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            chooseFolder(it)
        }
    }

    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        uri?.let {
            viewModel.exportCalendar(it) { success ->
                toast(if (success) R.string.export_ics_ok else R.string.export_ics_failed)
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let {
            viewModel.exportBackup(it) { success ->
                Toast.makeText(
                    context,
                    context.getString(if (success) R.string.backup_export_ok else R.string.backup_export_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            // The technical detail of a failure (second argument) is for developers; the person sees a clear message.
            viewModel.importBackup(it) { success, _ ->
                Toast.makeText(
                    context,
                    context.getString(if (success) R.string.backup_import_ok else R.string.import_invalid_file),
                    if (success) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val timeOffSummary = if (timeOff.isEmpty()) stringResource(R.string.time_off_none) else {
        val first = timeOff.first()
        val range = "${formatDateLabel(first.startEpochDay)} → ${formatDateLabel(first.endEpochDay)}"
        if (timeOff.size > 1) "$range  ${stringResource(R.string.time_off_more, timeOff.size - 1)}" else range
    }
    val autoBackupSummary = when {
        backupFolder == null -> stringResource(R.string.auto_backup_off)
        lastBackupDay == 0L -> stringResource(R.string.auto_backup_never)
        else -> stringResource(R.string.auto_backup_on, formatDateLabel(lastBackupDay))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text(text = stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }
        item {
            SettingsGroup(stringResource(R.string.settings_group_lessons)) {
                SettingRow(
                    title = stringResource(R.string.time_off_title),
                    summary = timeOffSummary,
                    onClick = { showTimeOffList = true }
                )
                HorizontalDivider()
                SettingRow(
                    title = stringResource(R.string.skip_public_holidays),
                    onClick = { viewModel.setSkipPublicHolidays(!skipPublic) }
                ) {
                    Switch(checked = skipPublic, onCheckedChange = { viewModel.setSkipPublicHolidays(it) })
                }
                HorizontalDivider()
                SettingRow(
                    title = stringResource(R.string.morning_title),
                    summary = if (morningEnabled) stringResource(R.string.morning_time, formatTime(morningMinutes))
                    else stringResource(R.string.morning_desc),
                    onClick = if (morningEnabled) {
                        {
                            TimePickerDialog(
                                context, { _, hour, minute -> setMorning(true, hour * 60 + minute) },
                                morningMinutes / 60, morningMinutes % 60, true
                            ).show()
                        }
                    } else null
                ) {
                    Switch(checked = morningEnabled, onCheckedChange = { setMorning(it, morningMinutes) })
                }
            }
        }
        item {
            SettingsGroup(stringResource(R.string.settings_group_data)) {
                SettingRow(
                    title = stringResource(R.string.auto_backup_title),
                    summary = autoBackupSummary,
                    onClick = { folderLauncher.launch(null) }
                ) {
                    if (backupFolder != null) {
                        TextButton(onClick = { chooseFolder(null) }) { Text(stringResource(R.string.auto_backup_stop)) }
                    }
                }
                HorizontalDivider()
                SettingRow(
                    title = stringResource(R.string.export_backup),
                    summary = stringResource(R.string.export_backup_sub),
                    onClick = { exportLauncher.launch(BACKUP_FILE_NAME) }
                )
                HorizontalDivider()
                SettingRow(
                    title = stringResource(R.string.import_backup),
                    summary = stringResource(R.string.import_backup_sub),
                    onClick = { importLauncher.launch(arrayOf("*/*")) }
                )
                HorizontalDivider()
                SettingRow(
                    title = stringResource(R.string.export_ics),
                    summary = stringResource(R.string.export_ics_desc),
                    onClick = { calendarLauncher.launch("tutoring_lessons.ics") }
                )
            }
        }
        item {
            SettingsGroup(stringResource(R.string.settings_group_privacy)) {
                SettingRow(
                    title = stringResource(R.string.app_lock_title),
                    summary = stringResource(R.string.app_lock_desc)
                ) {
                    Switch(
                        checked = lockEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !AppLock.isAvailable(context)) {
                                toast(R.string.app_lock_unavailable, long = true)
                            } else {
                                AppLock.setEnabled(context, enabled)
                                lockEnabled = enabled
                            }
                        }
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                SettingRow(
                    title = stringResource(R.string.clear_data_title),
                    summary = stringResource(R.string.clear_data_short),
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { showClearDataDialog = true }
                )
            }
        }
    }

    if (showTimeOffList) {
        AlertDialog(
            onDismissRequest = { showTimeOffList = false },
            title = { Text(stringResource(R.string.time_off_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = stringResource(R.string.time_off_desc), style = MaterialTheme.typography.bodySmall)
                    if (timeOff.isEmpty()) {
                        Text(text = stringResource(R.string.time_off_none), style = MaterialTheme.typography.bodyMedium)
                    }
                    timeOff.forEach { holiday ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${formatDateLabel(holiday.startEpochDay)} → ${formatDateLabel(holiday.endEpochDay)}",
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.deleteTeacherHoliday(holiday) }) {
                                Text(stringResource(R.string.delete))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimeOffPicker = true }) { Text(stringResource(R.string.time_off_add)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimeOffList = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    if (showTimeOffPicker) {
        HolidayRangePickerDialog(
            onDismiss = { showTimeOffPicker = false },
            onConfirm = { start, end ->
                viewModel.addTeacherHoliday(start, end)
                showTimeOffPicker = false
            }
        )
    }

    if (showClearDataDialog) {
        ClearDataDialog(
            onDismiss = { showClearDataDialog = false },
            onConfirm = {
                viewModel.clearAllData()
                showClearDataDialog = false
            }
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Card(modifier = Modifier.fillMaxWidth()) { Column(content = content) }
    }
}

/** One short line of a settings group: a title, an optional grey line below it and an optional control on the right. */
@Composable
private fun SettingRow(
    title: String,
    summary: String? = null,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun ClearDataDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var confirmText by remember { mutableStateOf("") }
    val keyword = stringResource(R.string.delete_confirmation_keyword)
    val isConfirmed = confirmText.trim().equals(keyword, ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.clear_data_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = stringResource(R.string.clear_data_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Text(text = stringResource(R.string.clear_data_guide), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = confirmText,
                    onValueChange = { confirmText = it },
                    label = { Text(stringResource(R.string.type_delete_confirm)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = isConfirmed,
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(R.string.clear_all_data_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
