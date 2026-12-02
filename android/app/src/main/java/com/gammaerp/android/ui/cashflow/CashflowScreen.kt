package com.gammaerp.android.ui.cashflow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.CashflowEntry
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.ReloadOnResume
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.pressScale
import com.gammaerp.android.domain.SHOP_ZONE
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CashflowViewModel @Inject constructor(private val store: LocalStore) : ViewModel() {
    private val _entries = MutableStateFlow<List<CashflowEntry>>(emptyList())
    val entries = _entries.asStateFlow()
    init { load() }
    fun load() { viewModelScope.launch { _entries.value = store.cashflow() } }
}

private const val DAY_MS = 86_400_000L

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun CashflowScreen(viewModel: CashflowViewModel = hiltViewModel()) {
    ReloadOnResume(viewModel::load)
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf("All") }
    var period by remember { mutableStateOf("All time") }
    var account by remember { mutableStateOf("All accounts") }
    var selected by remember { mutableStateOf<CashflowEntry?>(null) }
    val today = java.time.LocalDate.now(SHOP_ZONE)
    val todayStart = today.atStartOfDay(SHOP_ZONE).toInstant().toEpochMilli()
    val monthStart = today.withDayOfMonth(1).atStartOfDay(SHOP_ZONE).toInstant().toEpochMilli()
    val since = when (period) {
        "Today" -> todayStart
        "7 days" -> todayStart - 6 * DAY_MS
        "30 days" -> todayStart - 29 * DAY_MS
        "This month" -> monthStart
        else -> null
    }
    val accounts = listOf("All accounts") + entries.map { it.accountName }.filter { it.isNotBlank() }.distinct().sorted()
    val shown = entries.filter { entry ->
        (direction == "All" || (direction == "In" && entry.direction == "IN") || (direction == "Out" && entry.direction == "OUT") || (direction == "Transfers" && entry.direction == "MOVE")) &&
            (query.isBlank() || listOf(entry.id, entry.kind, entry.partyName, entry.accountName, entry.reference, entry.description).any { it.contains(query, true) }) &&
            (account == "All accounts" || entry.accountName.contains(account, true)) &&
            (since == null || runCatching { java.time.Instant.parse(entry.createdAt).toEpochMilli() }.getOrDefault(0L) >= since)
    }
    val inflowCents = shown.filter { it.direction == "IN" }.sumOf { it.amountCents }
    val outflowCents = shown.filter { it.direction == "OUT" }.sumOf { it.amountCents }
    val netCents = inflowCents - outflowCents
    ScreenScaffold(title = "Cashflow") { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                StatGrid(
                    items = listOf(
                        StatItem(
                            "Money in",
                            money(inflowCents),
                            quantityLabel(shown.count { it.direction == "IN" }, "entry", "entries"),
                            Tone.SUCCESS,
                        ),
                        StatItem(
                            "Money out",
                            money(outflowCents),
                            quantityLabel(shown.count { it.direction == "OUT" }, "entry", "entries"),
                            Tone.DANGER,
                        ),
                        StatItem(
                            "Net",
                            if (netCents < 0) "−" + money(-netCents) else money(netCents),
                            "transfers not counted",
                            if (netCents >= 0) Tone.SUCCESS else Tone.DANGER,
                        ),
                    ),
                )
            }
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search transactions") })
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "In", "Out", "Transfers").forEach { FilterChip(direction == it, { direction = it }, label = { Text(it) }) }
                }
            }
            item { DropdownField("Money account", accounts, account, { it }, { account = it }) }
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All time", "Today", "7 days", "30 days", "This month").forEach {
                        FilterChip(period == it, { period = it }, label = { Text(it) })
                    }
                }
            }
            if (shown.isEmpty()) item { EmptyState("No cash transactions match these filters.") }
            items(shown, key = { "${it.kind}:${it.id}" }) { entry ->
                Card(
                    Modifier.fillMaxWidth().clickable { selected = entry }.pressScale(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.partyName.ifBlank { entry.kind }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${entry.kind} · ${entry.reference}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatDateTime(entry.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (entry.direction == "MOVE") money(entry.amountCents) else (if (entry.isInflow) "+" else "−") + money(entry.amountCents), color = when (entry.direction) { "IN" -> MaterialTheme.colorScheme.primary; "OUT" -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurface }, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
    selected?.let { entry ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(entry.partyName.ifBlank { entry.kind }, style = MaterialTheme.typography.titleLarge)
                Text(formatDateTime(entry.createdAt), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Detail("Transaction", entry.id); Detail("Type", entry.kind); Detail("Direction", when (entry.direction) { "IN" -> "Money in"; "OUT" -> "Money out"; else -> "Account transfer" })
                Detail("Amount", money(entry.amountCents)); Detail("Account", entry.accountName.ifBlank { "Not selected" }); Detail("Reference", entry.reference.ifBlank { "—" }); Detail("Details", entry.description.ifBlank { "—" })
                TextButton(onClick = { selected = null }) { Text("Close") }
            }
        }
    }
}

@Composable private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, modifier = Modifier.widthIn(max = 220.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
