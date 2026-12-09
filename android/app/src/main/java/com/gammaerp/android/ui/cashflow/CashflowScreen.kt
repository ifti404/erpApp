package com.gammaerp.android.ui.cashflow

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.CashflowEntry
import com.gammaerp.android.data.OtherPayment
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.domain.SHOP_ZONE
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ReloadOnResume
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.pressScale
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LedgerUiState(
    val entries: List<CashflowEntry> = emptyList(),
    val wallets: WalletData = WalletData(),
    /** What the money accounts held before the first recorded entry. */
    val openingCents: Long = 0,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val sheetOpen: Boolean = false,
    /** IN, OUT or MOVE for a transfer between two accounts. */
    val mode: String = "IN",
    /** Set when a money in or money out entry is being corrected. */
    val editing: OtherPayment? = null,
    val formError: String? = null,
    val deleteOpen: Boolean = false,
)

@HiltViewModel
class LedgerViewModel @Inject constructor(private val store: LocalStore) : ViewModel() {

    private val _state = MutableStateFlow(LedgerUiState())
    val state: StateFlow<LedgerUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                val entries = store.cashflow()
                val wallets = runCatching { store.wallets() }.getOrDefault(WalletData())
                _state.update {
                    it.copy(
                        entries = entries,
                        wallets = wallets,
                        openingCents = wallets.accounts.sumOf { account -> account.openingCents },
                        error = null,
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not load the ledger.") }
            }
        }
    }

    fun openCreate(mode: String) =
        _state.update { it.copy(sheetOpen = true, mode = mode, editing = null, formError = null) }

    /** Only money in and money out can be corrected; other records own their own screens. */
    fun openEdit(entry: CashflowEntry) {
        if (entry.kind != "Money in" && entry.kind != "Money out") return
        viewModelScope.launch {
            val payment = store.otherPayments(500).firstOrNull { it.id == entry.id } ?: return@launch
            _state.update {
                it.copy(
                    sheetOpen = true,
                    mode = payment.direction,
                    editing = payment,
                    formError = null,
                )
            }
        }
    }

    fun closeSheet() = _state.update { it.copy(sheetOpen = false, editing = null, formError = null) }

    fun save(
        mode: String,
        amountCents: Long,
        chargeCents: Long,
        discountCents: Long,
        accountId: Int?,
        channelId: Int?,
        toAccountId: Int?,
        note: String,
        createdAt: String,
    ) {
        if (amountCents <= 0) {
            _state.update { it.copy(formError = "Enter an amount greater than zero.") }
            return
        }
        val wallets = _state.value.wallets
        val correcting = _state.value.editing != null
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                if (mode == "MOVE") {
                    if (accountId == null || toAccountId == null) {
                        _state.update { it.copy(busy = false, formError = "Pick both accounts.") }
                        return@launch
                    }
                    store.createTransfer(
                        fromAccountId = accountId,
                        toAccountId = toAccountId,
                        channelId = channelId,
                        channelName = wallets.channels.firstOrNull { it.id == channelId }?.name.orEmpty(),
                        amountCents = amountCents,
                        discountCents = discountCents,
                        chargeCents = chargeCents,
                        note = note,
                        createdAt = createdAt,
                    )
                } else {
                    val account = wallets.account(accountId)
                    val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                    val flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    )
                    val editing = _state.value.editing
                    if (editing == null) {
                        store.addOtherPayment(
                            direction = mode,
                            amountCents = amountCents,
                            chargeCents = chargeCents,
                            flow = flow,
                            note = note,
                            createdAt = createdAt,
                        )
                    } else {
                        store.updateOtherPayment(
                            id = editing.id,
                            direction = mode,
                            amountCents = amountCents,
                            chargeCents = chargeCents,
                            flow = flow,
                            note = note,
                            createdAt = createdAt,
                        )
                    }
                }
                _state.update {
                    it.copy(
                        busy = false,
                        sheetOpen = false,
                        editing = null,
                        notice = if (correcting) "Entry updated" else "Entry recorded",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the entry.") }
            }
        }
    }

    fun askDelete() {
        if (_state.value.editing == null) return
        _state.update { it.copy(deleteOpen = true) }
    }

    fun cancelDelete() = _state.update { it.copy(deleteOpen = false) }

    fun delete() {
        val editing = _state.value.editing ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, deleteOpen = false) }
            try {
                store.deleteOtherPayment(editing.id)
                _state.update {
                    it.copy(busy = false, sheetOpen = false, editing = null, notice = "${editing.id} deleted")
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not delete the entry.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}

private const val DAY_MS = 86_400_000L

@Composable
fun LedgerScreen(viewModel: LedgerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    ReloadOnResume(viewModel::load)
    val entries = state.entries
    var query by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf("All") }
    var period by remember { mutableStateOf("All time") }
    var account by remember { mutableStateOf("All accounts") }
    var selected by remember { mutableStateOf<CashflowEntry?>(null) }
    var newOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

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

    ScreenScaffold(
        title = "Ledger",
        snackbarHostState = snackbar,
        floatingActionButton = { PrimaryFab("New entry") { newOpen = true } },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                        StatItem(
                            "Opening balance",
                            money(state.openingCents),
                            quantityLabel(state.wallets.accounts.size, "account"),
                            Tone.INFO,
                        ),
                    ),
                )
            }
            item {
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search transactions") },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All", "In", "Out", "Transfers").forEach {
                        FilterChip(direction == it, { direction = it }, label = { Text(it) })
                    }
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
            if (shown.isEmpty()) item { EmptyState("No transactions match these filters.") }
            if (state.openingCents > 0) {
                item(key = "opening-balance") {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Opening balance",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    state.wallets.accounts.joinToString(" · ") { it.name },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                            Text(
                                "+" + money(state.openingCents),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
            items(shown, key = { "${it.kind}:${it.id}" }) { entry ->
                Card(
                    Modifier.fillMaxWidth().clickable { selected = entry }.pressScale(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.partyName.ifBlank { entry.kind },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${entry.kind} · ${entry.reference}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                formatDateTime(entry.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            if (entry.direction == "MOVE") money(entry.amountCents) else (if (entry.isInflow) "+" else "−") + money(entry.amountCents),
                            color = when (entry.direction) {
                                "IN" -> MaterialTheme.colorScheme.primary
                                "OUT" -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }
    }

    selected?.let { entry ->
        LedgerDetailSheet(
            entry = entry,
            canEdit = entry.kind == "Money in" || entry.kind == "Money out",
            onEdit = {
                selected = null
                viewModel.openEdit(entry)
            },
            onDismiss = { selected = null },
        )
    }

    if (newOpen) {
        LedgerEntrySheet(
            wallets = state.wallets,
            mode = "IN",
            editing = null,
            busy = state.busy,
            formError = null,
            allowModeChange = true,
            onDismiss = { newOpen = false },
            onSave = { mode, amount, charge, discount, accountId, channelId, toAccountId, note, createdAt ->
                newOpen = false
                viewModel.save(mode, amount, charge, discount, accountId, channelId, toAccountId, note, createdAt)
            },
        )
    }

    if (state.sheetOpen) {
        LedgerEntrySheet(
            wallets = state.wallets,
            mode = state.mode,
            editing = state.editing,
            busy = state.busy,
            formError = state.formError,
            allowModeChange = state.editing == null,
            onDismiss = viewModel::closeSheet,
            onSave = viewModel::save,
            onDelete = if (state.editing != null) viewModel::askDelete else null,
        )
    }

    if (state.deleteOpen) {
        ConfirmDialog(
            title = "Delete this entry?",
            message = "The account balance and the ledger totals change back as if it was never recorded.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = viewModel::delete,
            onDismiss = viewModel::cancelDelete,
        )
    }
}

@Composable
private fun LedgerDetailSheet(
    entry: CashflowEntry,
    canEdit: Boolean,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    FormSheet(
        title = entry.partyName.ifBlank { entry.kind },
        onDismiss = onDismiss,
        primaryLabel = if (canEdit) "Edit entry" else "Close",
        onPrimary = { if (canEdit) onEdit() else onDismiss() },
    ) {
        Text(formatDateTime(entry.createdAt), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        Detail("Transaction", entry.id)
        Detail("Type", entry.kind)
        Detail(
            "Direction",
            when (entry.direction) {
                "IN" -> "Money in"
                "OUT" -> "Money out"
                else -> "Account transfer"
            },
        )
        Detail("Amount", money(entry.amountCents))
        Detail("Account", entry.accountName.ifBlank { "Not selected" })
        Detail("Reference", entry.reference.ifBlank { "—" })
        Detail("Details", entry.description.ifBlank { "—" })
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.widthIn(max = 220.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One sheet for the three ways money moves by hand: in, out, and between two
 * of your own accounts. It replaces the separate money-in-out and transfer screens.
 */
@Composable
private fun LedgerEntrySheet(
    wallets: WalletData,
    mode: String,
    editing: OtherPayment?,
    busy: Boolean,
    formError: String?,
    allowModeChange: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Long, Long, Long, Int?, Int?, Int?, String, String) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var kind by remember(editing, mode) { mutableStateOf(editing?.direction ?: mode) }
    var amount by remember(editing) { mutableStateOf(editing?.let { plainAmount(it.amountCents) }.orEmpty()) }
    var charge by remember(editing) {
        mutableStateOf(editing?.let { if (it.chargeCents > 0) plainAmount(it.chargeCents) else "" }.orEmpty())
    }
    var discount by remember(editing) { mutableStateOf("") }
    var note by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var createdAt by remember(editing) { mutableStateOf(editing?.createdAt ?: java.time.Instant.now().toString()) }
    var accountId by remember(editing, wallets) {
        mutableStateOf(
            editing?.let { payment -> wallets.accounts.firstOrNull { it.name == payment.accountName }?.id }
                ?: wallets.accounts.firstOrNull()?.id,
        )
    }
    var channelId by remember(editing, wallets) {
        mutableStateOf(
            editing?.let { payment ->
                val account = wallets.accounts.firstOrNull { it.name == payment.accountName }
                wallets.channelsFor(account?.id).firstOrNull { it.name == payment.channelName }?.id
            },
        )
    }
    var toAccountId by remember(wallets) {
        mutableStateOf(wallets.accounts.firstOrNull { it.id != wallets.accounts.firstOrNull()?.id }?.id)
    }

    val amountCents = parseAmount(amount) ?: 0L
    val chargeCents = parseAmount(charge) ?: 0L
    val discountCents = parseAmount(discount) ?: 0L
    val transfer = kind == "MOVE"
    val ready = amountCents > 0 && (!transfer || (accountId != null && toAccountId != null && accountId != toAccountId))

    FormSheet(
        title = when {
            editing != null -> "Edit ${editing.id}"
            transfer -> "Move money between accounts"
            kind == "IN" -> "Money in"
            else -> "Money out"
        },
        onDismiss = onDismiss,
        primaryLabel = if (editing == null) "Record entry" else "Save entry",
        onPrimary = {
            onSave(kind, amountCents, chargeCents, discountCents, accountId, channelId, toAccountId, note.trim(), createdAt)
        },
        primaryEnabled = ready && !busy,
        busy = busy,
    ) {
        if (allowModeChange) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == "IN", onClick = { kind = "IN" }, label = { Text("Money in") })
                FilterChip(selected = kind == "OUT", onClick = { kind = "OUT" }, label = { Text("Money out") })
                FilterChip(selected = transfer, onClick = { kind = "MOVE" }, label = { Text("Transfer") })
            }
            Spacer(Modifier.height(12.dp))
        }
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        if (transfer) {
            DropdownField(
                label = "From account",
                options = wallets.accounts,
                selected = wallets.account(accountId),
                optionLabel = { "${it.name} · ${money(it.balanceCents)}" },
                onSelect = {
                    accountId = it.id
                    if (toAccountId == it.id) toAccountId = wallets.accounts.firstOrNull { other -> other.id != it.id }?.id
                    channelId = null
                },
            )
            Spacer(Modifier.height(10.dp))
            DropdownField(
                label = "To account",
                options = wallets.accounts,
                selected = wallets.account(toAccountId),
                optionLabel = { "${it.name} · ${money(it.balanceCents)}" },
                onSelect = {
                    toAccountId = it.id
                    if (accountId == it.id) accountId = wallets.accounts.firstOrNull { other -> other.id != it.id }?.id
                },
            )
            val fromChannels = wallets.channelsFor(accountId)
            if (fromChannels.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                DropdownField(
                    label = "Channel used",
                    options = fromChannels,
                    selected = fromChannels.firstOrNull { it.id == channelId },
                    optionLabel = { it.name },
                    onSelect = { channelId = it.id },
                    placeholder = "Choose channel",
                )
            }
        } else {
            AccountChannelFields(
                wallets = wallets,
                accountId = accountId,
                channelId = channelId,
                onAccount = {
                    accountId = it
                    channelId = null
                },
                onChannel = { channelId = it },
                accountLabel = "Account",
            )
        }
        Spacer(Modifier.height(12.dp))
        AmountField(label = if (transfer) "Amount sent" else "Amount", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmountField(
                label = if (transfer) "Charge" else "Extra charge",
                value = charge,
                onValueChange = { charge = it },
                modifier = Modifier.weight(1f),
                hint = if (transfer) "Fee deducted" else null,
            )
            if (transfer) {
                AmountField(
                    label = "Discount",
                    value = discount,
                    onValueChange = { discount = it },
                    modifier = Modifier.weight(1f),
                    hint = "Extra credited",
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                transfer -> "Lands in ${wallets.account(toAccountId)?.name ?: "—"}: " +
                    money((amountCents - chargeCents + discountCents).coerceAtLeast(0))
                kind == "IN" -> "Net in: " + money((amountCents - chargeCents).coerceAtLeast(0))
                else -> "Net out: " + money(amountCents + chargeCents)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (onDelete != null) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDelete, enabled = !busy) {
                Text("Delete this entry", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
