package com.cashbook.android.ui.savings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.TxnType
import com.cashbook.android.domain.balances
import com.cashbook.android.domain.debtLeft
import com.cashbook.android.domain.debtPaid
import com.cashbook.android.domain.fraction
import com.cashbook.android.domain.money
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.UiState
import com.cashbook.android.ui.components.Bar
import com.cashbook.android.ui.components.PotDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsScreen(state: UiState, viewModel: CashbookViewModel) {
    val pots = state.pots
    val balances = balances(pots, state.entries)
    var tab by rememberSaveable { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pot?>(null) }
    var actionsFor by remember { mutableStateOf<Pot?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    val role = if (tab == 0) PotRole.GOAL else PotRole.DEBT
    val list = pots.filter { it.role == role }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Goals") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Debts") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add")
            }
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            if (list.isEmpty()) {
                item {
                    Text(
                        if (tab == 0) "No goals yet." else "No debts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            items(list, key = { it.id }) { pot ->
                val balance = balances[pot.id] ?: 0L
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            actionError = null
                            actionsFor = pot
                        }
                        .padding(vertical = 8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(pot.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (pot.role == PotRole.GOAL) money(balance)
                            else money(debtLeft(pot.targetMinor, balance)),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (pot.role == PotRole.GOAL) {
                        Bar(fraction(balance, pot.targetMinor), Modifier.fillMaxWidth())
                        if (pot.targetMinor > 0L) {
                            Text(
                                "of ${money(pot.targetMinor)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Bar(
                            fraction(debtPaid(balance), pot.targetMinor),
                            Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${money(debtPaid(balance))} paid",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        PotDialog(
            role = editing?.role ?: role,
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = {
                viewModel.savePot(it)
                adding = false
                editing = null
            },
            onDelete = { viewModel.deletePot(it) },
        )
    }

    actionsFor?.let { pot ->
        val balance = balances[pot.id] ?: 0L
        val wallet = pots.firstOrNull { it.role == PotRole.WALLET }
        ModalBottomSheet(
            onDismissRequest = {
                actionsFor = null
                actionError = null
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(pot.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (pot.role == PotRole.GOAL) "${money(balance)} of ${money(pot.targetMinor)}"
                    else "${money(debtLeft(pot.targetMinor, balance))} left",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (pot.role == PotRole.GOAL) {
                    SheetAction("Add money") {
                        viewModel.openEntry(TxnType.MOVE, from = wallet?.id, to = pot.id)
                        actionsFor = null
                    }
                    SheetAction("Use money") {
                        viewModel.openEntry(TxnType.MOVE, from = pot.id, to = wallet?.id)
                        actionsFor = null
                    }
                } else {
                    SheetAction("Pay") {
                        viewModel.openEntry(TxnType.MOVE, from = wallet?.id, to = pot.id)
                        actionsFor = null
                    }
                }
                SheetAction("Edit") {
                    editing = pot
                    actionsFor = null
                }
                SheetAction("Delete", danger = true) {
                    val error = viewModel.deletePot(pot)
                    if (error == null) actionsFor = null else actionError = error
                }
                actionError?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetAction(text: String, danger: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
