package com.gammaerp.android.ui.courier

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.CourierPayout
import com.gammaerp.android.data.Sale
import com.gammaerp.android.domain.formatDate
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.FlowPills
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.CopyIconButton

@Composable
fun CourierScreen(
    onBack: () -> Unit,
    viewModel: CourierViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val data = state.data
    var pickMethod by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(title = "Courier payouts", onBack = onBack, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            if (data == null) {
                if (state.loading) item(key = "loading") { LoadingState() }
            } else {
                item(key = "stats") {
                    StatGrid(
                        items = listOf(
                            StatItem(
                                "Orders to settle",
                                data.awaiting.size.toString(),
                                "delivered COD orders",
                            ),
                            StatItem(
                                "COD with couriers",
                                money(data.methods.sumOf { it.codCents }),
                                "expected back",
                                if (data.methods.isEmpty()) Tone.NEUTRAL else Tone.WARNING,
                            ),
                            StatItem("Payouts recorded", data.payouts.size.toString(), "most recent first"),
                            StatItem(
                                "Return charges paid",
                                money(data.returnChargesCents),
                                "also kept as an expense",
                                if (data.returnChargesCents > 0) Tone.INFO else Tone.NEUTRAL,
                            ),
                        ),
                    )
                }
                item(key = "awaiting") {
                    SectionCard(
                        title = "Awaiting payout",
                        action = {
                            TextButton(onClick = { pickMethod = true }) { Text("New payout") }
                        },
                    ) {
                        if (data.methods.isEmpty()) {
                            EmptyState("Nothing waiting. Every COD order has been settled.")
                        } else {
                            data.methods.forEach { method ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(method.method, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            quantityLabel(method.orders, "order") + " waiting",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(money(method.codCents), style = MaterialTheme.typography.titleSmall)
                                        TextButton(onClick = { viewModel.openPayout(method.method) }) {
                                            Text("Payout")
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
                item(key = "history") {
                    SectionCard(title = "Payout history") {
                        if (data.payouts.isEmpty()) {
                            EmptyState("No payouts recorded yet.")
                        } else {
                            data.payouts.forEach { payout ->
                                PayoutRow(payout)
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickMethod && data != null) {
        // Pick the courier first, then its orders — the sheet needs the method.
        FormSheet(title = "Record payout", onDismiss = { pickMethod = false }) {
            if (data.methods.isEmpty()) {
                Text("Nothing waiting to be settled.", style = MaterialTheme.typography.bodyMedium)
            } else {
                data.methods.forEach { method ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                pickMethod = false
                                viewModel.openPayout(method.method)
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(method.method, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                quantityLabel(method.orders, "order") + " · " + money(method.codCents),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }

    val method = state.method
    if (method != null && data != null) {
        PayoutSheet(
            method = method,
            orders = data.awaiting.filter { it.deliveryMethod == method },
            wallets = state.wallets,
            busy = state.busy,
            onDismiss = viewModel::closePayout,
            onSave = { ids, amount, mode, fee, rate, note, ref, accountId, channelId, createdAt ->
                viewModel.savePayout(ids, amount, mode, fee, rate, note, ref, accountId, channelId, createdAt)
            },
        )
    }
}

/** One compact history row; the breakdown opens only when asked for. */
@Composable
private fun PayoutRow(payout: CourierPayout) {
    var open by remember(payout.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(payout.method, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${payout.id} · ${formatDate(payout.createdAt)} · ${quantityLabel(payout.orderCount, "order")} · " +
                        payout.payoutRef.ifBlank { "No ref" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(money(payout.amountCents), style = MaterialTheme.typography.titleSmall)
                StatusChip(
                    text = when {
                        payout.varianceCents == 0L -> "Exact"
                        payout.varianceCents > 0 -> "Extra ${money(payout.varianceCents)}"
                        else -> "Short ${money(-payout.varianceCents)}"
                    },
                    tone = when {
                        payout.varianceCents == 0L -> Tone.SUCCESS
                        payout.varianceCents > 0 -> Tone.WARNING
                        else -> Tone.DANGER
                    },
                )
            }
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Reference", payout.payoutRef.ifBlank { "No ref" })
            if (payout.orders.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Orders in this payout", style = MaterialTheme.typography.titleSmall)
                payout.orders.forEach { order ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                order.orderLabel + " · " + money(order.codCents),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "Tracking " + order.trackingId.ifBlank { "not recorded" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            KeyValueRow("COD collected", money(payout.codCents))
            KeyValueRow("Delivery charges", "−" + money(payout.deliveryChargeCents))
            KeyValueRow("Service fee", "−" + money(payout.serviceFeeCents))
            KeyValueRow("Expected", money(payout.expectedCents))
            KeyValueRow(
                "Received",
                money(payout.amountCents),
                valueColor = if (payout.varianceCents == 0L) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            if (payout.accountName.isNotBlank() || payout.channelName.isNotBlank()) {
                FlowPills(payout.accountName, payout.channelName)
            }
            if (payout.note.isNotBlank()) {
                Text(
                    payout.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { open = false }) { Text("Hide breakdown") }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun PayoutSheet(
    method: String,
    orders: List<Sale>,
    wallets: WalletData,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<String>, Long, String, Long, Int, String, String, Int?, Int?, String) -> Unit,
) {
    var picked by remember(orders) { mutableStateOf(orders.map { it.id }.toSet()) }
    var amount by remember(orders) { mutableStateOf<String?>(null) }
    var feeMode by remember { mutableStateOf("PERCENT") }
    var feePercent by remember { mutableStateOf("1") }
    var fixedFee by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var payoutRef by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var channelId by remember { mutableStateOf<Int?>(null) }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }

    val selected = orders.filter { it.id in picked }
    val codTotal = selected.sumOf { it.codCents }
    val deliveryTotal = selected.sumOf { it.deliveryChargeCents }
    // 1.5% is 149.99999 in binary, so truncating stored 1.49%. Round instead.
    val rateBps = java.lang.Math.round((feePercent.toDoubleOrNull() ?: 0.0) * 100).toInt().coerceIn(0, 10000)
    // COD → minus delivery → minus service fee = expected. The percentage is
    // taken on what is left after delivery, matching the saved payout.
    val base = (codTotal - deliveryTotal).coerceAtLeast(0)
    val serviceFeeCents = if (feeMode == "PERCENT") base * rateBps / 10000 else parseAmount(fixedFee) ?: 0L
    val expected = (base - serviceFeeCents).coerceAtLeast(0)
    val amountCents = amount?.let { parseAmount(it) ?: 0L } ?: expected
    val variance = amountCents - expected

    FormSheet(
        title = "$method payout",
        onDismiss = onDismiss,
        primaryLabel = "Record payout",
        onPrimary = {
            onSave(
                selected.map { it.id },
                amountCents,
                feeMode,
                serviceFeeCents,
                rateBps,
                note.trim(),
                payoutRef.trim(),
                accountId,
                channelId,
                createdAt,
            )
        },
        primaryEnabled = selected.isNotEmpty() && amountCents > 0,
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        Text(
            "Choose orders, then review the expected transfer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${selected.size} of ${orders.size} selected",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    picked = if (picked.size == orders.size) emptySet() else orders.map { it.id }.toSet()
                    amount = null
                },
            ) {
                Text(if (picked.size == orders.size) "Clear all" else "Select all")
            }
        }

        orders.forEach { order ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = order.id in picked,
                    onCheckedChange = { checked ->
                        picked = if (checked) picked + order.id else picked - order.id
                        amount = null
                    },
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        order.orderLabel + if (order.customerName.isNullOrBlank()) "" else " · ${order.customerName}",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${formatDate(order.createdAt)} · delivery ${money(order.deliveryChargeCents)}" +
                            if (order.trackingId.isNotBlank()) " · track ${order.trackingId}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(money(order.codCents), style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(12.dp))
        AmountField(
            label = "Amount received",
            value = amount ?: String.format(java.util.Locale.US, "%.2f", expected / 100.0),
            onValueChange = { amount = it },
            hint = "What actually reached you.",
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = feeMode == "PERCENT", onClick = { feeMode = "PERCENT" }, label = { Text("Percentage") })
            FilterChip(selected = feeMode == "FIXED", onClick = { feeMode = "FIXED" }, label = { Text("Fixed fee") })
        }
        if (feeMode == "PERCENT") {
            OutlinedTextField(
                value = feePercent,
                onValueChange = { feePercent = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                label = { Text("Service fee (%)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            AmountField(label = "Service fee", value = fixedFee, onValueChange = { fixedFee = it })
        }
        Spacer(Modifier.height(12.dp))
        AccountChannelFields(
            wallets = wallets,
            accountId = accountId,
            channelId = channelId,
            onAccount = {
                accountId = it
                channelId = null
            },
            onChannel = { channelId = it },
            accountLabel = "Money landed in",
        )
        Spacer(Modifier.height(12.dp))
        KeyValueRow("Total COD", money(codTotal))
        KeyValueRow("Delivery charges", "−" + money(deliveryTotal))
        KeyValueRow("After delivery", money(base))
        KeyValueRow(
            "Service fee" + if (feeMode == "PERCENT") " ($feePercent%)" else "",
            "−" + money(serviceFeeCents),
        )
        KeyValueRow("Expected payout", money(expected), emphasize = true)
        KeyValueRow("Received", money(amountCents))
        KeyValueRow(
            label = when {
                variance == 0L -> "Matches exactly"
                variance > 0 -> "Extra received"
                else -> "Short"
            },
            value = money(if (variance < 0) -variance else variance),
            emphasize = true,
            valueColor = when {
                variance == 0L -> MaterialTheme.colorScheme.primary
                variance < 0 -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.tertiary
            },
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = payoutRef,
            onValueChange = { payoutRef = it },
            label = { Text("Payout reference") },
            placeholder = { Text("Optional — the ref on the courier statement") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (payoutRef.isBlank()) {
            Text(
                "No ref — it will be saved and shown as “No ref”.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            placeholder = { Text("Optional") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "${quantityLabel(orders.size, "order")} in this batch · ${method} collects the COD",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
