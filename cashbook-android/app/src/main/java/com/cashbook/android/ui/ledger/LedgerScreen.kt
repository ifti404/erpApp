package com.cashbook.android.ui.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.dateLabel
import com.cashbook.android.domain.entryTouchesLedger
import com.cashbook.android.domain.monthLabel
import com.cashbook.android.domain.sortEntries
import com.cashbook.android.ui.CashbookViewModel
import com.cashbook.android.ui.UiState
import com.cashbook.android.ui.components.EntryRow

@Composable
fun LedgerScreen(state: UiState, viewModel: CashbookViewModel) {
    val pots = state.pots
    val filtered = state.entries.filter { entry ->
        entry.date.startsWith(state.month) &&
            (state.ledger == null || entryTouchesLedger(entry, pots, state.ledger))
    }
    val sorted = sortEntries(filtered)

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.goMonth(-1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(
                monthLabel(state.month),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = { viewModel.goMonth(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.ledger == null,
                onClick = { viewModel.setLedger(null) },
                label = { Text("All") },
            )
            FilterChip(
                selected = state.ledger == Ledger.PERSONAL,
                onClick = { viewModel.setLedger(Ledger.PERSONAL) },
                label = { Text("Personal") },
            )
            FilterChip(
                selected = state.ledger == Ledger.BUSINESS,
                onClick = { viewModel.setLedger(Ledger.BUSINESS) },
                label = { Text("Business") },
            )
        }
        if (sorted.isEmpty()) {
            Text(
                "No entries.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                var lastDate = ""
                sorted.forEach { entry ->
                    if (entry.date != lastDate) {
                        item(key = "header-${entry.date}") {
                            Text(
                                dateLabel(entry.date),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp),
                            )
                        }
                        lastDate = entry.date
                    }
                    item(key = entry.id) {
                        EntryRow(entry, pots) { viewModel.openEdit(entry) }
                    }
                }
            }
        }
    }
}
