package com.gammaerp.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class StatItem(
    val label: String,
    val value: String,
    val note: String? = null,
    val tone: Tone = Tone.NEUTRAL,
    val onClick: (() -> Unit)? = null,
    /** When set, the card counts to this value instead of showing [value] flat. */
    val cents: Long? = null,
)

/** 2 columns on phones, more as the window widens — no nested scrolling. */
@Composable
fun StatGrid(
    items: List<StatItem>,
    modifier: Modifier = Modifier,
    maxColumns: Int = 3,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 840.dp -> maxColumns
            maxWidth >= 560.dp -> 2.coerceAtMost(maxColumns)
            else -> 1.coerceAtLeast(2.coerceAtMost(maxColumns))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { item ->
                        BoxWithConstraints(Modifier.weight(1f)) {
                            StatCard(item, Modifier.fillMaxWidth())
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(item: StatItem, modifier: Modifier = Modifier) {
    val valueColor = when (item.tone) {
        Tone.SUCCESS -> MaterialTheme.colorScheme.primary
        Tone.DANGER -> MaterialTheme.colorScheme.error
        Tone.WARNING -> MaterialTheme.colorScheme.tertiary
        Tone.INFO -> MaterialTheme.colorScheme.secondary
        Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    val content: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                item.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            val cents = item.cents
            if (cents != null) {
                AnimatedMoney(cents = cents, style = MaterialTheme.typography.titleLarge, color = valueColor)
            } else {
                Text(
                    item.value,
                    style = MaterialTheme.typography.titleLarge,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!item.note.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    item.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (item.onClick != null) {
        Card(
            onClick = item.onClick,
            modifier = modifier.pressScale(),
            colors = colors,
            elevation = elevation,
            shape = RoundedCornerShape(22.dp),
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            colors = colors,
            elevation = elevation,
            shape = RoundedCornerShape(22.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangeSelector(
    selected: com.gammaerp.android.data.SalesRange,
    onSelect: (com.gammaerp.android.data.SalesRange) -> Unit,
    modifier: Modifier = Modifier,
    includeAll: Boolean = true,
) {
    val options = if (includeAll) {
        com.gammaerp.android.data.SalesRange.entries
    } else {
        com.gammaerp.android.data.SalesRange.entries.filter { it != com.gammaerp.android.data.SalesRange.ALL }
    }
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                label = { Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}
