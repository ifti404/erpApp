package com.cashbook.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cashbook.android.domain.AccountKind
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.parseAmount
import com.cashbook.android.domain.plainAmount

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PotDialog(
    role: PotRole,
    initial: Pot?,
    defaultLedger: Ledger = Ledger.PERSONAL,
    onDismiss: () -> Unit,
    onSave: (Pot) -> Unit,
    onDelete: ((Pot) -> String?)? = null,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var target by remember {
        mutableStateOf(
            initial?.let { if (it.targetMinor > 0L) plainAmount(it.targetMinor) else "" } ?: "",
        )
    }
    var opening by remember {
        mutableStateOf(
            initial?.let { if (it.openingMinor != 0L) plainAmount(it.openingMinor) else "" } ?: "",
        )
    }
    var kind by remember { mutableStateOf(initial?.kind ?: AccountKind.CASH) }
    var ledger by remember { mutableStateOf(initial?.ledger ?: defaultLedger) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val title = when (role) {
        PotRole.WALLET -> "Account"
        PotRole.GOAL -> "Goal"
        PotRole.DEBT -> "Debt"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (role == PotRole.WALLET) {
                    OutlinedTextField(
                        value = opening,
                        onValueChange = { opening = it },
                        placeholder = { Text("Starting balance") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccountKind.entries.forEach { k ->
                            FilterChip(
                                selected = kind == k,
                                onClick = { kind = k },
                                label = { Text(k.label()) },
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        placeholder = { Text(if (role == PotRole.GOAL) "Target" else "Amount owed") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = ledger == Ledger.PERSONAL,
                        onClick = { ledger = Ledger.PERSONAL },
                        label = { Text("Personal") },
                    )
                    FilterChip(
                        selected = ledger == Ledger.BUSINESS,
                        onClick = { ledger = Ledger.BUSINESS },
                        label = { Text("Business") },
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (initial != null && onDelete != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "Give it a name."
                    return@Button
                }
                val base = initial ?: Pot(name = name, role = role)
                onSave(
                    base.copy(
                        name = name.trim(),
                        role = role,
                        kind = kind,
                        ledger = ledger,
                        openingMinor = if (role == PotRole.WALLET) parseAmount(opening) ?: 0L else base.openingMinor,
                        targetMinor = if (role == PotRole.WALLET) 0L else parseAmount(target) ?: 0L,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete && initial != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${initial.name}?") },
            text = null,
            confirmButton = {
                TextButton(onClick = {
                    val result = onDelete(initial)
                    confirmDelete = false
                    if (result == null) onDismiss() else error = result
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private fun AccountKind.label(): String = when (this) {
    AccountKind.CASH -> "Cash"
    AccountKind.BANK -> "Bank"
    AccountKind.MOBILE -> "Mobile"
    AccountKind.CARD -> "Card"
}
