package com.cashbook.android.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cashbook.android.domain.Entry
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.TxnType
import com.cashbook.android.domain.dateLabel
import com.cashbook.android.domain.isoFromMillis
import com.cashbook.android.domain.millisFromIso
import com.cashbook.android.domain.parseAmount
import com.cashbook.android.domain.plainAmount
import com.cashbook.android.domain.todayIso
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.UiState
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(state: UiState, viewModel: CashbookViewModel) {
    val seed = state.sheet ?: return
    val pots = state.pots
    val editing = seed.editing
    val moneyPots = pots.filter { it.role != PotRole.DEBT }

    var amountInput by remember(seed) { mutableStateOf(editing?.let { plainAmount(it.amountMinor) } ?: "") }
    var type by remember(seed) { mutableStateOf(editing?.type ?: seed.type) }
    var fromId by remember(seed) {
        mutableStateOf(editing?.fromPotId ?: seed.fromPotId ?: moneyPots.firstOrNull()?.id)
    }
    var toId by remember(seed) {
        mutableStateOf(editing?.toPotId ?: seed.toPotId ?: moneyPots.firstOrNull { it.id != fromId }?.id)
    }
    var category by remember(seed) { mutableStateOf(editing?.category ?: "") }
    var label by remember(seed) { mutableStateOf(editing?.label ?: "") }
    var date by remember(seed) { mutableStateOf(editing?.date ?: todayIso()) }
    var note by remember(seed) { mutableStateOf(editing?.note ?: "") }
    var showDate by remember { mutableStateOf(false) }

    // Switching type must not leave a stale or missing pot behind.
    LaunchedEffect(type) {
        if (type != TxnType.OUT && toId == null) toId = moneyPots.firstOrNull()?.id
        if (type == TxnType.IN) {
            val target = pots.firstOrNull { it.id == toId }
            if (target == null || target.role == PotRole.DEBT) toId = moneyPots.firstOrNull()?.id
        } else if (fromId == null) {
            fromId = moneyPots.firstOrNull()?.id
        }
    }

    val minor = parseAmount(amountInput)
    val valid = minor != null && minor > 0L && when (type) {
        TxnType.IN -> toId != null
        TxnType.OUT -> fromId != null
        TxnType.MOVE -> fromId != null && toId != null && fromId != toId
    }

    Dialog(
        onDismissRequest = viewModel::closeSheet,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                // Everything but the Save button scrolls, so Save is always on screen.
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = viewModel::closeSheet,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close")
                        }
                        Spacer(Modifier.weight(1f))
                        if (editing != null) {
                            TextButton(onClick = { viewModel.deleteEntry(editing) }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Text(
                        text = "৳" + amountInput.ifEmpty { "0" },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TxnType.entries.forEach { t ->
                            FilterChip(
                                selected = type == t,
                                onClick = { type = t },
                                label = { Text(t.label()) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (type != TxnType.IN) {
                            PotPicker("From", moneyPots, fromId) { fromId = it }
                        }
                        if (type != TxnType.OUT) {
                            val options = if (type == TxnType.MOVE) pots.filter { it.id != fromId } else moneyPots
                            PotPicker("To", options, toId) { toId = it }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (type != TxnType.MOVE) {
                        ChipRow("Category", state.categories, category) { category = it }
                    }
                    ChipRow("Label", state.labels, label) { label = it }
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.padding(horizontal = 0.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveEntry(
                                    Entry(
                                        id = editing?.id ?: UUID.randomUUID().toString(),
                                        date = date,
                                        type = type,
                                        amountMinor = minor ?: 0L,
                                        fromPotId = if (type == TxnType.IN) null else fromId,
                                        toPotId = if (type == TxnType.OUT) null else toId,
                                        category = if (type == TxnType.MOVE) "" else category,
                                        label = label,
                                        note = note.trim(),
                                        createdAt = editing?.createdAt ?: System.currentTimeMillis(),
                                    ),
                                )
                            },
                            enabled = valid,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) { Text("Save") }
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    NumberPad(onKey = { key -> amountInput = press(amountInput, key) })
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { showDate = true },
                            label = { Text(dateLabel(date)) },
                            leadingIcon = { Icon(Icons.Filled.Today, contentDescription = null) },
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            placeholder = { Text("Note") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    if (showDate) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = millisFromIso(date))
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { date = isoFromMillis(it) }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = dateState)
        }
    }
}

/** One compact line that opens a picker list only when tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PotPicker(label: String, pots: List<Pot>, selected: String?, onSelect: (String) -> Unit) {
    if (pots.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val chosen = pots.firstOrNull { it.id == selected }

    Surface(
        onClick = { open = true },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().height(44.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                chosen?.name ?: "Choose",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    pots.forEach { pot ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelect(pot.id)
                                    open = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(pot.name, style = MaterialTheme.typography.bodyLarge)
                            if (pot.id == selected) {
                                Text(
                                    "✓",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ChipRow(title: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    if (options.isEmpty()) return
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(if (selected == option) "" else option) },
                label = { Text(option) },
            )
        }
    }
    HorizontalDivider(Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

private fun TxnType.label(): String = when (this) {
    TxnType.IN -> "In"
    TxnType.OUT -> "Out"
    TxnType.MOVE -> "Move"
}

private fun press(current: String, key: String): String = when (key) {
    "⌫" -> current.dropLast(1)
    "." -> when {
        current.contains(".") -> current
        current.isEmpty() -> "0."
        else -> "$current."
    }
    else -> when {
        current.length >= 12 -> current
        current.contains(".") ->
            if (current.substringAfter(".").length >= 2) current else current + key
        current == "0" -> key
        else -> current + key
    }
}
