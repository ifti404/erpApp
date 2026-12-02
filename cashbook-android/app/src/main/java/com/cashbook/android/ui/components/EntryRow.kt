package com.cashbook.android.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cashbook.android.domain.Entry
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.TxnType
import com.cashbook.android.domain.money

@Composable
fun EntryRow(entry: Entry, pots: List<Pot>, onClick: () -> Unit) {
    val from = pots.firstOrNull { it.id == entry.fromPotId }
    val to = pots.firstOrNull { it.id == entry.toPotId }
    val title = when (entry.type) {
        TxnType.IN -> to?.name ?: "Money in"
        TxnType.OUT -> from?.name ?: "Spending"
        TxnType.MOVE -> "${from?.name ?: "?"} → ${to?.name ?: "?"}"
    }
    val amount = when (entry.type) {
        TxnType.IN -> "+" + money(entry.amountMinor)
        TxnType.OUT -> "−" + money(entry.amountMinor)
        TxnType.MOVE -> money(entry.amountMinor)
    }
    val color = when (entry.type) {
        TxnType.IN -> MaterialTheme.colorScheme.primary
        TxnType.OUT -> MaterialTheme.colorScheme.onSurface
        TxnType.MOVE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val subtitle = listOf(entry.category, entry.label, entry.note)
        .filter { it.isNotBlank() }
        .joinToString("  ·  ")

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Text(
            amount,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}
