package com.example.tutoringtracker.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Tariff

@Composable
fun TariffsScreen(viewModel: MainViewModel) {
    val tariffs by viewModel.tariffs.collectAsState()
    var editingTariff by remember { mutableStateOf<Tariff?>(null) }
    var tariffToDelete by remember { mutableStateOf<Tariff?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tariffs, key = { it.id }) { tariff ->
                Card(modifier = Modifier.fillMaxWidth().clickable { editingTariff = tariff }) {
                    Text(text = tariff.getLabel(), modifier = Modifier.padding(16.dp))
                }
            }
        }
        FloatingActionButton(
            onClick = { editingTariff = Tariff(name = "", amount = 0.0) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_tariff))
        }
    }

    editingTariff?.let { tariff ->
        TariffDialog(
            tariff = tariff,
            onDismiss = { editingTariff = null },
            onSave = { updatedTariff -> viewModel.saveTariff(updatedTariff); editingTariff = null },
            onDelete = { targetTariff -> tariffToDelete = targetTariff; editingTariff = null }
        )
    }

    tariffToDelete?.let { tariff ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_tariff, tariff.name),
            onConfirm = { viewModel.deleteTariff(tariff) },
            onDismiss = { tariffToDelete = null }
        )
    }
}

@Composable
private fun TariffDialog(
    tariff: Tariff,
    onDismiss: () -> Unit,
    onSave: (Tariff) -> Unit,
    onDelete: (Tariff) -> Unit
) {
    var name by remember(tariff.id) { mutableStateOf(tariff.name) }
    var amountText by remember(tariff.id) { mutableStateOf(if (tariff.amount == 0.0) "" else tariff.amount.toString()) }
    var rateType by remember(tariff.id) { mutableStateOf(tariff.type) }
    var packageLessonsText by remember(tariff.id) { mutableStateOf(tariff.packageLessons.toString()) }
    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull()
    val parsedPackageLessons = packageLessonsText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(if (tariff.id == 0L) R.string.new_tariff else R.string.edit_tariff)) },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                enabled = name.isNotBlank() && parsedAmount != null && parsedAmount >= 0 && (rateType != RateType.PACKAGE || parsedPackageLessons > 0),
                onClick = { onSave(tariff.copy(name = name.trim(), amount = parsedAmount ?: 0.0, type = rateType, packageLessons = if (rateType == RateType.PACKAGE) parsedPackageLessons else 4)) }
            ) { Text(text = stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (tariff.id != 0L) {
                    TextButton(onClick = { onDelete(tariff) }) {
                        Text(text = stringResource(R.string.delete))
                    }
                }
                TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.cancel)) }
            }
        }
    )
}
