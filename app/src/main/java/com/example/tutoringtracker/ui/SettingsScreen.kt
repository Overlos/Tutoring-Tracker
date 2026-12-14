package com.example.tutoringtracker.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(text = stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
                    Text(text = stringResource(R.string.backup_desc), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = { exportLauncher.launch(BACKUP_FILE_NAME) }) {
                            Text(stringResource(R.string.export_backup))
                        }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                            Text(stringResource(R.string.import_backup))
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.time_off_title), style = MaterialTheme.typography.titleMedium)
                    Text(text = stringResource(R.string.time_off_desc), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = stringResource(R.string.skip_public_holidays), modifier = Modifier.weight(1f))
                        Switch(checked = skipPublic, onCheckedChange = { viewModel.setSkipPublicHolidays(it) })
                    }
                    if (timeOff.isEmpty()) {
                        Text(text = stringResource(R.string.time_off_none), style = MaterialTheme.typography.bodySmall)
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
                    OutlinedButton(onClick = { showTimeOffPicker = true }) { Text(stringResource(R.string.time_off_add)) }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = stringResource(R.string.morning_title), style = MaterialTheme.typography.titleMedium)
                            Text(text = stringResource(R.string.morning_desc), style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = morningEnabled, onCheckedChange = { setMorning(it, morningMinutes) })
                    }
                    if (morningEnabled) {
                        OutlinedButton(onClick = {
                            TimePickerDialog(
                                context, { _, hour, minute -> setMorning(true, hour * 60 + minute) },
                                morningMinutes / 60, morningMinutes % 60, true
                            ).show()
                        }) { Text(stringResource(R.string.morning_time, formatTime(morningMinutes))) }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.auto_backup_title), style = MaterialTheme.typography.titleMedium)
                    Text(text = stringResource(R.string.auto_backup_desc), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = when {
                            backupFolder == null -> stringResource(R.string.auto_backup_off)
                            lastBackupDay == 0L -> stringResource(R.string.auto_backup_never)
                            else -> stringResource(R.string.auto_backup_on, formatDateLabel(lastBackupDay))
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { folderLauncher.launch(null) }) {
                            Text(stringResource(R.string.auto_backup_choose))
                        }
                        if (backupFolder != null) {
                            TextButton(onClick = { chooseFolder(null) }) { Text(stringResource(R.string.auto_backup_stop)) }
                        }
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.export_ics_title), style = MaterialTheme.typography.titleMedium)
                    Text(text = stringResource(R.string.export_ics_desc), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { calendarLauncher.launch("tutoring_lessons.ics") }) {
                        Text(stringResource(R.string.export_ics))
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = stringResource(R.string.app_lock_title), style = MaterialTheme.typography.titleMedium)
                        Text(text = stringResource(R.string.app_lock_desc), style = MaterialTheme.typography.bodyMedium)
                    }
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.clear_data_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(text = stringResource(R.string.clear_data_warning), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { showClearDataDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.clear_all_data_action))
                    }
                }
            }
        }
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
