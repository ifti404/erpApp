package com.gammaerp.android.ui.otherpayments

import android.widget.Toast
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.OtherPayment
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FlowPills
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.rowPressScale

@Composable
fun OtherPaymentsScreen(
    onBack: () -> Unit,
    viewModel: OtherPaymentsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var directionFilter by remember { mutableStateOf("All") }
    val shown = when (directionFilter) {
        "In" -> state.payments.filter { it.direction == "IN" }
        "Out" -> state.payments.filter { it.direction == "OUT" }
        else -> state.payments
    }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Other payments",
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = { PrimaryFab("New payment", viewModel::openCreate) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            item(key = "stats") {
                StatGrid(
                    items = listOf(
                        StatItem("Total in", money(state.payments.filter { it.direction == "IN" }.sumOf { it.netCents }), "money received"),
                        StatItem("Total out", money(state.payments.filter { it.direction == "OUT" }.sumOf { it.netCents }), "money paid"),
                    ),
                )
            }
            item(key = "filters") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "In", "Out").forEach { filter ->
                        FilterChip(
                            selected = directionFilter == filter,
                            onClick = { directionFilter = filter },
                            label = { Text(filter) },
                        )
                    }
                }
            }
            if (state.loading && state.payments.isEmpty()) {
                item(key = "loading") { LoadingState() }
            }
            if (!state.loading && state.payments.isEmpty()) {
                item(key = "empty") {
                    EmptyState("No other payments yet", "Record money in or out that is not tied to a customer or supplier.")
                }
            }
            items(shown, key = { it.id }) { payment ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.openEdit(payment) }.rowPressScale(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (payment.direction == "IN") "Money in" else "Money out", style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${payment.id} · ${formatDateTime(payment.createdAt)}" + if (payment.note.isNotBlank()) " · ${payment.note}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            FlowPills(
                                accountName = payment.accountName,
                                channelName = payment.channelName,
                                chargeCents = payment.chargeCents,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(money(payment.netCents), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (state.sheetOpen) {
        val editing = state.editing
        OtherPaymentSheet(
            initial = editing,
            direction = state.direction,
            wallets = state.wallets,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeSheet,
            onSave = viewModel::save,
            onDelete = editing?.let { payment -> { viewModel.delete(payment) } },
        )
    }
}

@Composable
private fun OtherPaymentSheet(
    initial: OtherPayment?,
    direction: String,
    wallets: WalletData,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (String, Long, Long, Int?, Int?, String, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var dir by remember(initial) { mutableStateOf(initial?.direction ?: direction) }
    var amount by remember(initial) {
        mutableStateOf(initial?.let { plainAmount(it.amountCents) } ?: "")
    }
    var charge by remember(initial) {
        mutableStateOf(initial?.let { if (it.chargeCents > 0) plainAmount(it.chargeCents) else "" } ?: "")
    }
    var note by remember(initial) { mutableStateOf(initial?.note.orEmpty()) }
    var createdAt by remember(initial) { mutableStateOf(initial?.createdAt ?: java.time.Instant.now().toString()) }
    var accountId by remember(initial, wallets) {
        mutableStateOf(
            initial?.let { payment -> wallets.accounts.firstOrNull { it.name == payment.accountName }?.id }
                ?: wallets.accounts.firstOrNull()?.id,
        )
    }
    var channelId by remember(initial, wallets) {
        mutableStateOf(
            initial?.let { payment ->
                val account = wallets.accounts.firstOrNull { it.name == payment.accountName }
                wallets.channelsFor(account?.id).firstOrNull { it.name == payment.channelName }?.id
            },
        )
    }
    var confirmDelete by remember { mutableStateOf(false) }
    val amountCents = parseAmount(amount) ?: 0L
    val chargeCents = parseAmount(charge) ?: 0L

    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            title = "Delete this payment?",
            message = "The wallet balance and the cashflow total change back as if it was never recorded.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    FormSheet(
        title = if (initial == null) "New payment" else "Edit ${initial.id}",
        onDismiss = onDismiss,
        primaryLabel = "Save payment",
        onPrimary = { onSave(dir, amountCents, chargeCents, accountId, channelId, note.trim(), createdAt) },
        primaryEnabled = amountCents > 0,
        busy = busy,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = dir == "IN", onClick = { dir = "IN" }, label = { Text("Money in") })
            FilterChip(selected = dir == "OUT", onClick = { dir = "OUT" }, label = { Text("Money out") })
        }
        Spacer(Modifier.height(12.dp))
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        AmountField(label = "Amount", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(10.dp))
        AmountField(label = "Extra charge", value = charge, onValueChange = { charge = it })
        Spacer(Modifier.height(12.dp))
        AccountChannelFields(
            wallets = wallets,
            accountId = accountId,
            channelId = channelId,
            onAccount = { accountId = it; channelId = null },
            onChannel = { channelId = it },
            accountLabel = "Account",
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Net " + money(if (dir == "IN") (amountCents - chargeCents).coerceAtLeast(0) else (amountCents + chargeCents)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (onDelete != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                Text("Delete this payment", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}