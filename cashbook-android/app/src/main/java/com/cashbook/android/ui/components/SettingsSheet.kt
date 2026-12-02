package com.cashbook.android.ui.components

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.balances
import com.cashbook.android.domain.money
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.UiState
import com.cashbook.android.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: UiState,
    mode: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    viewModel: CashbookViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val balances = balances(state.pots, state.entries)
    val wallets = state.pots.filter { it.role == PotRole.WALLET }
    var editingPot by remember { mutableStateOf<Pot?>(null) }
    var addingPot by remember { mutableStateOf(false) }
    var confirmErase by remember { mutableStateOf(false) }
    var confirmRestoreSnapshot by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.exportJson().toByteArray()) }
                    ?: error("No stream")
            }.isSuccess
            notice = if (ok) "Backup saved." else "Couldn't save the backup."
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            notice = if (text == null) "Couldn't read that file." else viewModel.importJson(text) ?: "Restored."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item { GroupTitle("Theme") }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { m ->
                                FilterChip(
                                    selected = mode == m,
                                    onClick = { onTheme(m) },
                                    label = { Text(m.label) },
                                )
                            }
                        }
                    }
                    item { GroupTitle("Accounts", top = 20.dp) }
                    if (wallets.isEmpty()) {
                        item {
                            Text(
                                "No accounts yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(wallets, key = { it.id }) { wallet ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingPot = wallet }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(wallet.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (wallet.ledger == Ledger.BUSINESS) "Business" else "Personal",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                money(balances[wallet.id] ?: 0L),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item { AddRow("Add account") { addingPot = true } }

                    item { GroupTitle("Categories", top = 20.dp) }
                    item { Note("Used for money in and out.") }
                    item {
                        ListEditor(
                            items = state.categories,
                            placeholder = "New category",
                            onAdd = viewModel::addCategory,
                            onRemove = viewModel::removeCategory,
                        )
                    }

                    item { GroupTitle("Labels", top = 20.dp) }
                    item { Note("A short tag for any entry.") }
                    item {
                        ListEditor(
                            items = state.labels,
                            placeholder = "New label",
                            onAdd = viewModel::addLabel,
                            onRemove = viewModel::removeLabel,
                        )
                    }

                    item { GroupTitle("Data", top = 20.dp) }
                    item { RowItem("Back up to file") { exportLauncher.launch("cashbook-backup.json") } }
                    item {
                        RowItem("Restore from file") {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }
                    }
                    state.snapshotAt?.let { saved ->
                        item { RowItem("Undo last erase / restore") { confirmRestoreSnapshot = true } }
                        item { Note("Snapshot saved ${ago(saved)}.") }
                    }
                    item { RowItem("Erase everything", danger = true) { confirmErase = true } }
                    notice?.let {
                        item {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (addingPot || editingPot != null) {
        PotDialog(
            role = PotRole.WALLET,
            initial = editingPot,
            defaultLedger = editingPot?.ledger ?: Ledger.PERSONAL,
            onDismiss = { addingPot = false; editingPot = null },
            onSave = {
                viewModel.savePot(it)
                addingPot = false
                editingPot = null
            },
            onDelete = { viewModel.deletePot(it) },
        )
    }

    if (confirmRestoreSnapshot) {
        AlertDialog(
            onDismissRequest = { confirmRestoreSnapshot = false },
            title = { Text("Undo last erase / restore?") },
            text = { Text("Brings back everything as it was before your last erase or restore.") },
            confirmButton = {
                TextButton(onClick = {
                    notice = viewModel.undoDestructive() ?: "Brought back."
                    confirmRestoreSnapshot = false
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestoreSnapshot = false }) { Text("Cancel") } },
        )
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Erase everything?") },
            text = { Text("All accounts, goals, debts, entries, categories and labels will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.eraseAll()
                    confirmErase = false
                    onDismiss()
                }) { Text("Erase", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmErase = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListEditor(
    items: List<String>,
    placeholder: String,
    onAdd: (String) -> String?,
    onRemove: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.padding(bottom = 4.dp)) {
        if (items.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items.forEach { item ->
                    InputChip(
                        selected = false,
                        onClick = {},
                        label = { Text(item) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove $item",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onRemove(item) },
                            )
                        },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    error = null
                },
                placeholder = { Text(placeholder) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                val result = onAdd(input)
                if (result == null) {
                    if (input.isNotBlank()) input = ""
                    error = null
                } else {
                    error = result
                }
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Add")
            }
        }
        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun GroupTitle(text: String, top: androidx.compose.ui.unit.Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = top, bottom = 6.dp),
    )
}

private fun ago(millis: Long): String = DateUtils.getRelativeTimeSpanString(
    millis,
    System.currentTimeMillis(),
    DateUtils.MINUTE_IN_MILLIS,
).toString()

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun AddRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun RowItem(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Column {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
