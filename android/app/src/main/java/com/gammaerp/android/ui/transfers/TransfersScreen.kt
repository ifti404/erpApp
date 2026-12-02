package com.gammaerp.android.ui.transfers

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.Transfer
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone

@Composable
fun TransfersScreen(
    onBack: () -> Unit,
    viewModel: TransfersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Transfers",
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = {
            if (state.wallets.accounts.size >= 2) {
                PrimaryFab("New transfer", viewModel::openSheet)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.loading && state.wallets.accounts.isEmpty()) {
                item(key = "loading") { LoadingState() }
            }
            if (state.wallets.accounts.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        "No money accounts yet",
                        "Add your bKash, bank or cash accounts in Settings → Money accounts, then transfers show up here.",
                    )
                }
            } else {
                item(key = "stats") {
                    StatGrid(
                        items = listOf(
                            StatItem(
                                "Across all accounts",
                                money(state.wallets.totalBalanceCents),
                                "${state.wallets.accounts.size} accounts",
                                Tone.SUCCESS,
                            ),
                        ),
                    )
                }
                item(key = "balances") {
                    SectionCard(title = "Balances") {
                        state.wallets.accounts.forEachIndexed { index, account ->
                            if (index > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(account.name, style = MaterialTheme.typography.bodyLarge)
                                    val channels = state.wallets.channelsFor(account.id)
                                    Text(
                                        if (channels.isEmpty()) {
                                            "No channels"
                                        } else {
                                            channels.joinToString(", ") { it.name }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    money(account.balanceCents),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (account.balanceCents < 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Balances follow the account you pick on every sale, payment, purchase, expense and payout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "history-head") {
                    Text("Transfer history", style = MaterialTheme.typography.titleSmall)
                }
                if (state.wallets.transfers.isEmpty()) {
                    item(key = "history-empty") { EmptyState("No transfers recorded yet.") }
                }
                items(state.wallets.transfers, key = { it.id }) { transfer ->
                    TransferCard(transfer)
                }
            }
        }
    }

    if (state.sheetOpen) {
        TransferSheet(
            wallets = state.wallets,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeSheet,
            onSave = viewModel::save,
        )
    }
}

@Composable
private fun TransferCard(transfer: Transfer) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${transfer.fromAccountName} → ${transfer.toAccountName}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${transfer.id} · ${formatDateTime(transfer.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f))
                        CopyIconButton(transfer.id, "Transfer ID")
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(money(transfer.amountCents), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (transfer.channelName.isNotBlank()) {
                    StatusChip("via ${transfer.channelName}", Tone.NEUTRAL)
                }
                StatusChip("landed ${money(transfer.receivedCents)}", Tone.SUCCESS)
                if (transfer.chargeCents > 0) StatusChip("fee ${money(transfer.chargeCents)}", Tone.WARNING)
                if (transfer.discountCents > 0) StatusChip("bonus ${money(transfer.discountCents)}", Tone.INFO)
            }
            if (transfer.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    transfer.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TransferSheet(
    wallets: WalletData,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (Int?, Int?, Int?, String, Long, Long, Long, String, String) -> Unit,
) {
    var from by remember { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var to by remember {
        mutableStateOf<Int?>(wallets.accounts.firstOrNull { it.id != wallets.accounts.firstOrNull()?.id }?.id)
    }
    var channelId by remember { mutableStateOf<Int?>(null) }
    var amount by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }

    val amountCents = parseAmount(amount) ?: 0L
    val discountCents = parseAmount(discount) ?: 0L
    val chargeCents = parseAmount(charge) ?: 0L
    val received = amountCents - chargeCents + discountCents

    FormSheet(
        title = "Move money",
        onDismiss = onDismiss,
        primaryLabel = "Record transfer",
        onPrimary = {
            val channelName = wallets.channels.firstOrNull { it.id == channelId }?.name.orEmpty()
            onSave(from, to, channelId, channelName, amountCents, discountCents, chargeCents, note.trim(), createdAt)
        },
        primaryEnabled = from != null && to != null && from != to && amountCents > 0,
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        DropdownField(
            label = "From account",
            options = wallets.accounts,
            selected = wallets.account(from),
            optionLabel = { "${it.name} · ${money(it.balanceCents)}" },
            onSelect = {
                from = it.id
                if (to == it.id) to = wallets.accounts.firstOrNull { other -> other.id != it.id }?.id
                channelId = null
            },
        )
        Spacer(Modifier.height(10.dp))
        DropdownField(
            label = "To account",
            options = wallets.accounts,
            selected = wallets.account(to),
            optionLabel = { "${it.name} · ${money(it.balanceCents)}" },
            onSelect = {
                to = it.id
                if (from == it.id) from = wallets.accounts.firstOrNull { other -> other.id != it.id }?.id
            },
        )
        val fromChannels = wallets.channelsFor(from)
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
        Spacer(Modifier.height(12.dp))
        AmountField(label = "Amount sent", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmountField(
                label = "Charge",
                value = charge,
                onValueChange = { charge = it },
                modifier = Modifier.weight(1f),
                hint = "Fee deducted",
            )
            AmountField(
                label = "Discount",
                value = discount,
                onValueChange = { discount = it },
                modifier = Modifier.weight(1f),
                hint = "Extra credited",
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        KeyValueRow("Leaves ${wallets.account(from)?.name ?: "—"}", money(amountCents))
        KeyValueRow("Lands in ${wallets.account(to)?.name ?: "—"}", money(received), emphasize = true)
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
