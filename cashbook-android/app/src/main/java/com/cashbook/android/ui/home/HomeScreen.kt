package com.cashbook.android.ui.home

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.PotRole
import com.cashbook.android.domain.TxnType
import com.cashbook.android.domain.balances
import com.cashbook.android.domain.debtLeft
import com.cashbook.android.domain.money
import com.cashbook.android.domain.sortEntries
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.UiState
import com.cashbook.android.ui.components.EntryRow
import com.cashbook.android.ui.components.PotDialog

@Composable
fun HomeScreen(
    state: UiState,
    viewModel: CashbookViewModel,
    onSettings: () -> Unit,
) {
    val pots = state.pots
    val balances = balances(pots, state.entries)
    val recent = sortEntries(state.entries).take(3)
    var editing by remember { mutableStateOf<Pot?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Cashbook",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Settings")
                }
            }
        }
        item {
            LedgerCard(
                title = "Personal",
                ledger = Ledger.PERSONAL,
                pots = pots,
                balances = balances,
                onPot = { editing = it },
                onQuickAdd = { wallet ->
                    viewModel.openEntry(TxnType.OUT, from = wallet.id, to = wallet.id)
                },
            )
        }
        item {
            LedgerCard(
                title = "Business",
                ledger = Ledger.BUSINESS,
                pots = pots,
                balances = balances,
                onPot = { editing = it },
                onQuickAdd = { wallet ->
                    viewModel.openEntry(TxnType.OUT, from = wallet.id, to = wallet.id)
                },
            )
        }
        if (pots.isEmpty()) {
            item {
                Text(
                    "No accounts yet. Add your accounts, categories and labels from the menu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                "Recent",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (recent.isEmpty()) {
            item {
                Text(
                    "No entries yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(recent, key = { "recent-${it.id}" }) { entry ->
                EntryRow(entry, pots) { viewModel.openEdit(entry) }
            }
        }
    }

    editing?.let { pot ->
        PotDialog(
            role = pot.role,
            initial = pot,
            onDismiss = { editing = null },
            onSave = {
                viewModel.savePot(it)
                editing = null
            },
            onDelete = { viewModel.deletePot(it) },
        )
    }
}

@Composable
private fun LedgerCard(
    title: String,
    ledger: Ledger,
    pots: List<Pot>,
    balances: Map<String, Long>,
    onPot: (Pot) -> Unit,
    onQuickAdd: (Pot) -> Unit,
) {
    val wallets = pots.filter { it.role == PotRole.WALLET && it.ledger == ledger }
    val goals = pots.filter { it.role == PotRole.GOAL && it.ledger == ledger }
    val debts = pots.filter { it.role == PotRole.DEBT && it.ledger == ledger }
    val cash = wallets.sumOf { balances[it.id] ?: 0L }
    val saved = goals.sumOf { balances[it.id] ?: 0L }
    val owed = debts.sumOf { debtLeft(it.targetMinor, balances[it.id] ?: 0L) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                money(cash),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            if (saved > 0L || owed > 0L) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (saved > 0L) {
                        Text(
                            "${money(saved)} in goals",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (owed > 0L) {
                        Text(
                            "${money(owed)} owed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (wallets.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "No accounts",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                wallets.forEach { wallet ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onPot(wallet) }
                                .padding(top = 10.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(wallet.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                money(balances[wallet.id] ?: 0L),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        IconButton(
                            onClick = { onQuickAdd(wallet) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "New entry in ${wallet.name}",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
