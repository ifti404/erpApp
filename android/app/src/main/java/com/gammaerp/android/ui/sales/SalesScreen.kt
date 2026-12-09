package com.gammaerp.android.ui.sales

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.KpiMode
import com.gammaerp.android.data.Sale
import com.gammaerp.android.data.DeliveryStatus
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.ProductVariant
import com.gammaerp.android.data.SaleEditLine
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.KpiKey
import com.gammaerp.android.domain.SaleFilters
import com.gammaerp.android.domain.SaleStatusFilter
import com.gammaerp.android.domain.SalesKpi
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.paymentLabel
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.domain.receiptMessage
import com.gammaerp.android.domain.whatsappLink
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.CountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.pressScale
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.InlineWarning
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.RangeSelector
import com.gammaerp.android.ui.components.ReloadOnResume
import com.gammaerp.android.ui.components.FlowPills
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.openExternal
import com.gammaerp.android.ui.navigation.Routes
import kotlinx.coroutines.launch

@Composable
fun SalesScreen(
    onNavigate: (String) -> Unit,
    statusArg: String = "ALL",
    queryArg: String = "",
    viewModel: SalesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ReloadOnResume(viewModel::load)

    LaunchedEffect(statusArg) { viewModel.setStatusFromNav(statusArg) }
    LaunchedEffect(queryArg) { if (queryArg.isNotBlank()) viewModel.onQueryChange(queryArg) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var payTarget by remember { mutableStateOf<Sale?>(null) }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Sales",
        snackbarHostState = snackbar,
        floatingActionButton = {
            PrimaryFab("New sale") { onNavigate(Routes.SELL) }
        },
        actions = { KpiModeToggle(mode = state.kpiMode, onChange = viewModel::setKpiMode) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "kpis") {
                Column {
                    StatGrid(
                        items = state.kpis.map { kpi ->
                            StatItem(
                                label = kpi.label,
                                value = when (state.kpiMode) {
                                    KpiMode.COUNT -> kpi.count.toString()
                                    KpiMode.AMOUNT -> money(kpi.amountCents)
                                },
                                note = if (kpi.key == KpiKey.TOTAL) state.range.label else null,
                                tone = when (kpi.key) {
                                    KpiKey.TOTAL -> Tone.INFO
                                    KpiKey.IN_TRANSIT -> Tone.NEUTRAL
                                    KpiKey.ON_HOLD -> Tone.WARNING
                                    KpiKey.REVERSED -> Tone.DANGER
                                },
                                onClick = { viewModel.onKpiClick(kpi.key) },
                            )
                        },
                    )
                }
            }

            if (state.filters.activeCount > 0) {
                item(key = "active-filters") {
                    ActiveFilterChips(
                        filters = state.filters,
                        onClearStatus = viewModel::clearStatus,
                        onClearDelivery = viewModel::clearDelivery,
                        onClearRange = viewModel::clearRange,
                        onClearCustomer = viewModel::clearCustomer,
                        onClearAccount = viewModel::clearAccount,
                        onClearChannel = viewModel::clearChannel,
                    )
                }
            }

            item(key = "count") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        quantityLabel(state.visible.size, "order") + " shown",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.summary.reversedCount > 0) {
                            Text(
                                quantityLabel(state.summary.reversedCount, "reversed"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        BadgedBox(
                            badge = {
                                if (state.filters.activeCount > 0) {
                                    Badge { Text(state.filters.activeCount.toString()) }
                                }
                            },
                        ) {
                            IconButton(onClick = viewModel::openFilters) {
                                Icon(Icons.Filled.FilterList, contentDescription = "Filters")
                            }
                        }
                    }
                }
            }

            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }

            if (state.loading && state.orders.isEmpty()) {
                item(key = "loading") { LoadingState("Loading orders…") }
            }

            if (!state.loading && state.visible.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "No orders match",
                        body = if (state.query.isNotBlank() || state.filters.activeCount > 0) {
                            "Try a different search or clear a filter."
                        } else {
                            "Record your first sale with the + button."
                        },
                    )
                }
            }

            items(state.visible, key = { it.id }) { sale ->
                SaleCard(
                    sale = sale,
                    onOpen = { viewModel.select(sale) },
                    onEdit = { viewModel.edit(sale) },
                    onReverse = { viewModel.askReverse(sale) },
                )
            }
        }
    }

    if (state.filtersOpen) {
        FiltersSheet(
            initial = state.filters,
            wallets = state.wallets,
            deliveryMethods = state.deliveryMethods,
            onDismiss = viewModel::closeFilters,
            onApply = viewModel::applyFilters,
        )
    }

    state.selected?.let { sale ->
        SaleDetailSheet(
            sale = sale,
            onDismiss = viewModel::closeDetail,
            onEdit = { viewModel.edit(sale) },
            onReverse = { viewModel.askReverse(sale) },
            onStatus = { viewModel.setDeliveryStatus(sale, it) },
            onPay = { payTarget = sale },
        )
    }

    payTarget?.let { sale ->
        PayDueSheet(
            sale = sale,
            wallets = state.wallets,
            busy = state.busy,
            onDismiss = { payTarget = null },
            onPay = { amount, method, charge, accountId, channelId, note, createdAt ->
                payTarget = null
                viewModel.payDue(sale, amount, method, charge, accountId, channelId, note, createdAt)
            },
        )
    }

    state.editing?.let { sale ->
        SaleEditSheet(sale, state.deliveryMethods, state.editProducts, state.busy, viewModel::closeEdit, viewModel::saveEdit)
    }

    state.reverseTarget?.let { sale ->
        ReverseSheet(
            sale = sale,
            wallets = state.wallets,
            busy = state.busy,
            onDismiss = viewModel::cancelReverse,
            onConfirm = { kind, note, charge, accountId, channelId ->
                viewModel.reverse(kind, note, charge, accountId, channelId)
            },
        )
    }
}

/**
 * Eye icon: open means amounts are visible, struck through means the cards show
 * order counts instead.
 */
@Composable
internal fun KpiModeToggle(mode: KpiMode, onChange: (KpiMode) -> Unit) {
    IconButton(
        onClick = { onChange(if (mode == KpiMode.COUNT) KpiMode.AMOUNT else KpiMode.COUNT) },
        modifier = Modifier.testTag("kpi-mode-toggle"),
    ) {
        Icon(
            imageVector = if (mode == KpiMode.COUNT) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (mode == KpiMode.COUNT) "Show amounts" else "Show quantities",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActiveFilterChips(
    filters: SaleFilters,
    onClearStatus: () -> Unit,
    onClearDelivery: () -> Unit,
    onClearRange: () -> Unit,
    onClearCustomer: () -> Unit,
    onClearAccount: () -> Unit,
    onClearChannel: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (filters.status != SaleStatusFilter.ALL) {
            DismissChip(filters.status.label, onClearStatus)
        }
        if (filters.delivery.isNotBlank()) {
            DismissChip(filters.delivery, onClearDelivery)
        }
        if (filters.range != SalesRange.ALL) {
            DismissChip(filters.range.label, onClearRange)
        }
        if (filters.customer.isNotBlank()) {
            DismissChip(filters.customer, onClearCustomer)
        }
        if (filters.account.isNotBlank()) {
            DismissChip(filters.account, onClearAccount)
        }
        if (filters.channel.isNotBlank()) {
            DismissChip("via ${filters.channel}", onClearChannel)
        }
    }
}

@Composable
private fun DismissChip(label: String, onDismiss: () -> Unit) {
    AssistChip(
        onClick = onDismiss,
        label = { Text(label, maxLines = 1) },
        trailingIcon = {
            Icon(Icons.Filled.Close, contentDescription = "Remove filter", modifier = Modifier.size(16.dp))
        },
    )
}

@Composable
internal fun SaleCard(
    sale: Sale,
    onOpen: () -> Unit,
    onEdit: () -> Unit = {},
    onReverse: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val canReverse = !sale.isReversed && sale.payoutId == null

    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().pressScale(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            sale.orderLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        CopyIconButton(sale.orderLabel, "Order ID")
                        if (sale.deliveryMethod.isNotBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.LocalShipping,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    sale.deliveryMethod,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Text(
                        formatDateTime(sale.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // The courier handles stay on the card, not only inside the detail.
                    val references = listOfNotNull(
                        sale.trackingId.takeIf { it.isNotBlank() }?.let { "Track $it" },
                        sale.payoutRef.takeIf { it.isNotBlank() }?.let { "Payout $it" },
                    )
                    if (references.isNotEmpty()) {
                        Text(
                            references.joinToString("  ·  "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Order actions for ${sale.orderLabel}",
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("View order") },
                            leadingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onOpen()
                            },
                        )
                        if (canReverse) DropdownMenuItem(
                            text = { Text("Edit order details") },
                            leadingIcon = { Icon(Icons.Filled.Numbers, contentDescription = null) },
                            onClick = { menuOpen = false; onEdit() },
                        )
                        if (canReverse) {
                            DropdownMenuItem(
                                text = { Text("Delete / cancel order") },
                                leadingIcon = { Icon(Icons.Filled.Undo, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onReverse()
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        sale.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (sale.customerPhone.isNotBlank()) {
                        Text(
                            sale.customerPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (sale.customerAddress.isNotBlank()) {
                        Text(
                            sale.customerAddress,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    SaleStatusChip(sale)
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        sale.isReversed -> if (sale.reversalKind == "returned") "Returned" else "Voided"
                        sale.dueCents > 0 -> "${money(sale.dueCents)} still due"
                        sale.codCents > 0 -> "Cash on delivery"
                        else -> paymentLabel(sale.paymentMethod)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    money(sale.totalCents),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            FlowPills(
                accountName = sale.accountName,
                channelName = sale.channelName,
                chargeCents = sale.chargeCents,
            )
        }
    }
}

@Composable
private fun SaleStatusChip(sale: Sale) {
    when {
        sale.deliveryStatus == DeliveryStatus.RETURNED || sale.deliveryStatus == DeliveryStatus.CANCELLED -> StatusChip(sale.deliveryStatus.label, Tone.DANGER)
        sale.deliveryStatus == DeliveryStatus.HOLD -> StatusChip(sale.deliveryStatus.label, Tone.WARNING)
        sale.deliveryStatus == DeliveryStatus.DELIVERED || sale.deliveryStatus == DeliveryStatus.PAID ->
            StatusChip(sale.deliveryStatus.label, Tone.SUCCESS)
        sale.deliveryStatus == DeliveryStatus.IN_TRANSIT -> StatusChip(sale.deliveryStatus.label, Tone.INFO)
        else -> StatusChip(sale.deliveryStatus.label, Tone.NEUTRAL)
    }
}

@Composable
private fun SaleDetailSheet(
    sale: Sale,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onReverse: () -> Unit,
    onStatus: (DeliveryStatus) -> Unit,
    onPay: () -> Unit,
) {
    val canReverse = !sale.isReversed && sale.payoutId == null

    FormSheet(
        title = "${sale.orderLabel} · ${money(sale.totalCents)}",
        onDismiss = onDismiss,
        primaryLabel = if (canReverse) "Edit order" else null,
        onPrimary = if (canReverse) onEdit else null,
    ) {
        if (sale.isReversed) {
            InlineWarning(
                text = "${if (sale.reversalKind == "returned") "Returned" else "Voided"} on ${
                    formatDateTime(sale.reversedAt ?: "")
                }. Stock is back and this order no longer counts in revenue or profit." +
                    if (sale.reversalNote.isNotBlank()) " Note: ${sale.reversalNote}" else "",
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(
            formatDateTime(sale.createdAt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (!sale.isReversed) {
            val statuses = listOf(sale.deliveryStatus) + sale.nextStatuses
            DropdownField(
                label = "Status",
                options = statuses,
                selected = sale.deliveryStatus,
                optionLabel = { it.label },
                onSelect = onStatus,
            )
            Text(
                if (sale.isCourierDelivery) {
                    "Courier order: mark it in transit, delivered or on hold here. It becomes paid only when you record the courier payout."
                } else {
                    "Self pickup: mark it paid once the customer has handed over the money."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }

        SectionCard(title = "Customer") {
            Text(sale.displayName, style = MaterialTheme.typography.bodyLarge)
            if (sale.customerPhone.isNotBlank()) {
                Text(
                    sale.customerPhone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sale.customerAddress.isNotBlank()) {
                Text(
                    sale.customerAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sale.deliveryMethod.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Delivery · ${sale.deliveryMethod}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowPills(
                accountName = sale.accountName,
                channelName = sale.channelName,
                chargeCents = sale.chargeCents,
            )
        }

        Spacer(Modifier.height(12.dp))
        SectionCard(title = "Items") {
            if (sale.items.isEmpty()) {
                Text(
                    "No line items were stored for this order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                sale.items.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(
                            item.name + item.variantLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() + " × ${item.qty}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(money(item.lineTotalCents), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionCard(title = "Totals") {
            KeyValueRow("Subtotal", money(sale.subtotalCents))
            if (sale.discountCents > 0) KeyValueRow("Discount", "− ${money(sale.discountCents)}")
            if (sale.deliveryChargeCents > 0) KeyValueRow("Delivery charge", "+ ${money(sale.deliveryChargeCents)}")
            if (sale.extraChargeCents > 0) KeyValueRow("Extra charge", "+ ${money(sale.extraChargeCents)}")
            if (sale.chargeCents > 0) KeyValueRow("Charge", "+ ${money(sale.chargeCents)}")
            KeyValueRow("Total", money(sale.totalCents), emphasize = true)
            KeyValueRow("Advance paid", money(sale.advanceCents))
            KeyValueRow("Cash on delivery", money(sale.codCents))
            val collected = sale.advanceCents + sale.codCents
            if (collected > sale.totalCents) KeyValueRow("Collected above total", money(collected - sale.totalCents))
            if (sale.trackingId.isNotBlank()) KeyValueRow("Courier tracking ID", sale.trackingId)
            if (sale.payoutRef.isNotBlank()) KeyValueRow("Payout ref", sale.payoutRef)
            if (sale.dueCents > 0) {
                KeyValueRow(
                    "Left unpaid",
                    money(sale.dueCents),
                    emphasize = true,
                    valueColor = MaterialTheme.colorScheme.error,
                )
            }
            KeyValueRow(
                "Profit on this order",
                money(sale.profitCents),
                valueColor = if (sale.profitCents >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }

        if (sale.dueCents > 0 && !sale.isReversed && sale.payoutId == null) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "Customer owes ${money(sale.dueCents)}") {
                Text(
                    "This part was sold on credit. Record the payment here when the customer hands it over; " +
                        "it goes into the ledger and clears this order's due.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onPay, modifier = Modifier.fillMaxWidth()) {
                    Text("Receive payment")
                }
            }
        }

        if (sale.note.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text("Note: ${sale.note}", style = MaterialTheme.typography.bodySmall)
        }

        if (canReverse) {
            TextButton(onClick = onReverse) {
                Text(
                    "Delete / cancel order",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

    }
}

@Composable
private fun SaleEditSheet(sale: Sale, methods: List<String>, products: List<Product>, busy: Boolean, onDismiss: () -> Unit, onSave: (List<SaleEditLine>, String, String, String, String, Long, Long, Long, Long, String, String, String) -> Unit) {
    val lines = remember(sale.id) { mutableStateListOf<EditLine>().apply { sale.items.forEach { add(EditLine(it.productId ?: -1, it.variantId, it.name, it.variantLabel, it.qty.toString(), it.unitPriceCents, it.unitCostCents)) } } }
    var name by remember(sale.id) { mutableStateOf(sale.customerName.orEmpty()) }
    var phone by remember(sale.id) { mutableStateOf(sale.customerPhone) }
    var address by remember(sale.id) { mutableStateOf(sale.customerAddress) }
    var method by remember(sale.id) { mutableStateOf(sale.deliveryMethod) }
    var tracking by remember(sale.id) { mutableStateOf(sale.trackingId) }
    var note by remember(sale.id) { mutableStateOf(sale.note) }
    var createdAt by remember(sale.id) { mutableStateOf(sale.createdAt) }
    var discount by remember(sale.id) { mutableStateOf(String.format(java.util.Locale.US, "%.2f", sale.discountCents / 100.0)) }
    var deliveryCharge by remember(sale.id) { mutableStateOf(String.format(java.util.Locale.US, "%.2f", sale.deliveryChargeCents / 100.0)) }
    var advance by remember(sale.id) { mutableStateOf(String.format(java.util.Locale.US, "%.2f", sale.advanceCents / 100.0)) }
    var cod by remember(sale.id) { mutableStateOf(String.format(java.util.Locale.US, "%.2f", sale.codCents / 100.0)) }
    var addProduct by remember { mutableStateOf<Product?>(null) }
    var addVariant by remember { mutableStateOf<ProductVariant?>(null) }
    val subtotal = lines.sumOf { it.unitPriceCents * (it.qty.toIntOrNull() ?: 0) }
    val total = subtotal - (parseAmount(discount) ?: 0L).coerceAtMost(subtotal) + (parseAmount(deliveryCharge) ?: 0L) + sale.chargeCents
    val advanceCents = parseAmount(advance) ?: 0L
    val codCents = parseAmount(cod) ?: 0L
    FormSheet(title = "Edit ${sale.orderLabel}", onDismiss = onDismiss, primaryLabel = "Save changes", busy = busy,
        primaryEnabled = lines.isNotEmpty() && advanceCents + codCents <= total,
        onPrimary = { onSave(lines.filter { it.productId > 0 && (it.qty.toIntOrNull() ?: 0) > 0 }.map { SaleEditLine(it.productId, it.qty.toInt(), it.variantId, it.unitPriceCents, it.unitCostCents) }, name, phone, address, method, parseAmount(discount) ?: 0L, parseAmount(deliveryCharge) ?: 0L, advanceCents, codCents, note, createdAt, tracking) }) {
        Spacer(Modifier.height(12.dp))
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(10.dp))
        Text("Items", style = MaterialTheme.typography.titleSmall)
        lines.forEachIndexed { index, line ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(line.name + line.variantLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    Text("${money(line.unitPriceCents)} each", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(line.qty, { lines[index] = line.copy(qty = it.filter(Char::isDigit)) }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.width(78.dp))
                TextButton(onClick = { lines.removeAt(index) }) { Text("Remove") }
            }
        }
        val activeProducts = products.filter { it.active }
        if (activeProducts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            DropdownField("Add product", activeProducts, addProduct, { it.name }, { product -> addProduct = product; addVariant = product.variants.firstOrNull() })
            if (addProduct?.variants?.isNotEmpty() == true) DropdownField("Variant", addProduct!!.variants, addVariant, { "${it.label} · ${it.sku} (${it.stock})" }, { addVariant = it })
            TextButton(onClick = {
                val product = addProduct ?: return@TextButton
                val variant = addVariant
                if (product.variants.isEmpty() || variant != null) lines += EditLine(product.id, variant?.id, product.name, variant?.label.orEmpty(), "1", product.priceCents, product.costCents)
            }, enabled = addProduct != null && (addProduct?.variants.isNullOrEmpty() || addVariant != null)) { Text("Add item") }
        }
        Spacer(Modifier.height(8.dp))
        AmountField("Discount", discount, { discount = it })
        Spacer(Modifier.height(8.dp))
        AmountField("Delivery charge", deliveryCharge, { deliveryCharge = it })
        Spacer(Modifier.height(8.dp))
        AmountField("Advance received", advance, { advance = it })
        Spacer(Modifier.height(8.dp))
        AmountField("Cash on delivery", cod, { cod = it })
        KeyValueRow("Revised total", money(total), emphasize = true)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Customer name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(phone, { phone = it }, label = { Text("Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(address, { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        DropdownField("Courier partner", listOf("") + methods, method, { it.ifBlank { "Self pickup / no courier" } }, { method = it })
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            tracking,
            { tracking = it },
            label = { Text("Courier tracking ID") },
            placeholder = { Text("The number the courier gave you") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
    }
}

private data class EditLine(val productId: Int, val variantId: Int?, val name: String, val variantLabel: String, val qty: String, val unitPriceCents: Long, val unitCostCents: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersSheet(
    initial: SaleFilters,
    wallets: WalletData?,
    deliveryMethods: List<String>,
    onDismiss: () -> Unit,
    onApply: (SaleFilters) -> Unit,
) {
    var status by remember { mutableStateOf(initial.status) }
    var delivery by remember { mutableStateOf(initial.delivery) }
    var range by remember { mutableStateOf(initial.range) }
    var customer by remember { mutableStateOf(initial.customer) }
    var account by remember { mutableStateOf(initial.account) }
    var channel by remember { mutableStateOf(initial.channel) }
    val accounts = wallets?.accounts.orEmpty()
    val channelOptions = wallets?.channels.orEmpty()
        .filter { account.isBlank() || it.accountName == account }

    FormSheet(
        title = "Filter orders",
        onDismiss = onDismiss,
        primaryLabel = "Apply filters",
        onPrimary = {
            onApply(
                SaleFilters(
                    status = status,
                    delivery = delivery,
                    range = range,
                    customer = customer,
                    account = account,
                    channel = channel,
                ),
            )
        },
    ) {
        FieldLabel("Status")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SaleStatusFilter.entries.forEach { option ->
                FilterChip(
                    selected = status == option,
                    onClick = { status = option },
                    label = { Text(option.label) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        DropdownField(
            label = "Delivery method",
            options = listOf("") + deliveryMethods,
            selected = delivery,
            optionLabel = { if (it.isBlank()) "Any method" else it },
            onSelect = { delivery = it },
            placeholder = "Any method",
        )

        Spacer(Modifier.height(14.dp))
        FieldLabel("Date range")
        RangeSelector(selected = range, onSelect = { range = it }, includeAll = true)


        if (accounts.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            DropdownField(
                label = "Money account",
                options = listOf<String?>(null) + accounts.map { it.name },
                selected = account.takeIf { it.isNotBlank() },
                optionLabel = { it ?: "Any account" },
                onSelect = {
                    account = it.orEmpty()
                    channel = ""
                },
                placeholder = "Any account",
            )
            if (channelOptions.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                DropdownField(
                    label = "Channel",
                    options = listOf<String?>(null) + channelOptions.map { it.name }.distinct(),
                    selected = channel.takeIf { it.isNotBlank() },
                    optionLabel = { it ?: "Any channel" },
                    onSelect = { channel = it.orEmpty() },
                    placeholder = "Any channel",
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = customer,
            onValueChange = { customer = it },
            label = { Text("Customer name or phone") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))
        TextButton(
            onClick = {
                status = SaleStatusFilter.ALL
                delivery = ""
                range = SalesRange.ALL
                customer = ""
                account = ""
                channel = ""
            },
        ) { Text("Reset all filters") }
    }
}

@Composable
private fun ReverseSheet(
    sale: Sale,
    wallets: WalletData,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (kind: String, note: String, returnChargeCents: Long, accountId: Int?, channelId: Int?) -> Unit,
) {
    var kind by remember { mutableStateOf("void") }
    var note by remember { mutableStateOf("") }
    var returnCharge by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var channelId by remember { mutableStateOf<Int?>(null) }
    val returnChargeCents = parseAmount(returnCharge) ?: 0L

    FormSheet(
        title = "Close ${sale.orderLabel}",
        onDismiss = onDismiss,
        primaryLabel = if (kind == "returned") "Confirm return" else "Delete / cancel order",
        onPrimary = {
            onConfirm(
                kind,
                note.trim(),
                if (kind == "returned") returnChargeCents else 0L,
                accountId,
                channelId,
            )
        },
        busy = busy,
    ) {
        Text(
            "Every item goes back into stock and ${sale.orderLabel} stops counting in revenue and profit. Money already collected stays on the customer's record.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        FieldLabel("What happened")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = kind == "void",
                onClick = { kind = "void" },
                label = { Text("Cancelled") },
            )
            FilterChip(
                selected = kind == "returned",
                onClick = { kind = "returned" },
                label = { Text("Returned") },
            )
        }
        if (kind == "returned") {
            Spacer(Modifier.height(14.dp))
            AmountField(
                label = "Return courier charge",
                value = returnCharge,
                onValueChange = { returnCharge = it },
                hint = "Leave blank if the customer paid the return charge.",
            )
            if (returnChargeCents > 0) {
                Spacer(Modifier.height(10.dp))
                AccountChannelFields(
                    wallets = wallets,
                    accountId = accountId,
                    channelId = channelId,
                    onAccount = {
                        accountId = it
                        channelId = null
                    },
                    onChannel = { channelId = it },
                    accountLabel = "Return charge paid from",
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Saved as an expense (${com.gammaerp.android.data.RETURN_COURIER_CATEGORY}) and counted with courier payouts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            placeholder = { Text("Optional — what happened") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Orders already settled in a courier payout cannot be reversed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Collects the rest of a credit order and clears its due. */
@Composable
private fun PayDueSheet(
    sale: Sale,
    wallets: WalletData,
    busy: Boolean,
    onDismiss: () -> Unit,
    onPay: (Long, String, Long, Int?, Int?, String, String) -> Unit,
) {
    var amount by remember(sale.id) {
        mutableStateOf(String.format(java.util.Locale.US, "%.2f", sale.dueCents / 100.0))
    }
    var method by remember(sale.id) { mutableStateOf("cash") }
    var charge by remember(sale.id) { mutableStateOf("") }
    var note by remember(sale.id) { mutableStateOf("") }
    var accountId by remember(sale.id, wallets) { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var channelId by remember(sale.id) { mutableStateOf<Int?>(null) }
    var createdAt by remember(sale.id) { mutableStateOf(java.time.Instant.now().toString()) }

    val amountCents = (parseAmount(amount) ?: 0L).coerceIn(0L, sale.dueCents)
    val chargeCents = parseAmount(charge) ?: 0L
    val needsAccount = wallets.accounts.isNotEmpty() && wallets.account(accountId) == null

    FormSheet(
        title = "Payment for ${sale.orderLabel}",
        onDismiss = onDismiss,
        primaryLabel = "Record payment",
        onPrimary = {
            onPay(amountCents, method, chargeCents, accountId, channelId, note.trim(), createdAt)
        },
        primaryEnabled = amountCents > 0 && !needsAccount && !busy,
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        Text(
            "${sale.displayName} still owes ${money(sale.dueCents)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        AmountField(label = "Amount received", value = amount, onValueChange = { amount = it })
        Spacer(Modifier.height(12.dp))
        FieldLabel("Paid by")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("cash" to "Cash", "transfer" to "Transfer").forEach { (value, label) ->
                FilterChip(
                    selected = method == value,
                    onClick = { method = value },
                    label = { Text(label) },
                )
            }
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
            accountLabel = "Money goes into",
        )
        Spacer(Modifier.height(12.dp))
        AmountField(
            label = "Channel charge",
            value = charge,
            onValueChange = { charge = it },
            hint = "Optional fee the account took out of this payment.",
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        KeyValueRow("Order due", money(sale.dueCents))
        KeyValueRow("Paying now", money(amountCents))
        KeyValueRow(
            "Still due after this",
            money((sale.dueCents - amountCents).coerceAtLeast(0)),
            emphasize = true,
        )
    }
}
