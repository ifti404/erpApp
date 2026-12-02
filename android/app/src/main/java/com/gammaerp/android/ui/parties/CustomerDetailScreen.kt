package com.gammaerp.android.ui.parties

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.CustomerDetail
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.domain.formatDate
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.reminderMessage
import com.gammaerp.android.domain.whatsappLink
import com.gammaerp.android.ui.LocalAppChrome
import com.gammaerp.android.ui.components.ConfirmDialog
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.openExternal
import kotlinx.coroutines.launch

@Composable
fun CustomerDetailScreen(
    onBack: () -> Unit,
    viewModel: CustomerDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val chrome = LocalAppChrome.current
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val detail = state.detail
    val customerPhone = detail?.customer?.phone.orEmpty()

    ScreenScaffold(
        title = detail?.customer?.name ?: "Customer",
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            if (customerPhone.isNotBlank() && (detail?.balanceCents ?: 0) > 0) {
                IconButton(
                    onClick = {
                        val link = whatsappLink(
                            customerPhone,
                            reminderMessage(
                                detail?.customer?.name.orEmpty(),
                                detail?.balanceCents ?: 0,
                                chrome.shopName,
                            ),
                        )
                        val opened = link != null && openExternal(context, link)
                        if (!opened) {
                            scope.launch { snackbar.showSnackbar("Could not open WhatsApp on this device.") }
                        }
                    },
                ) {
                    Icon(Icons.Filled.Send, contentDescription = "Send WhatsApp reminder")
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            if (detail == null) {
                if (state.loading) item(key = "loading") { LoadingState() }
            } else {
                item(key = "stats") { CustomerHeader(detail) }
                item(key = "pay") {
                    Button(
                        onClick = viewModel::openPay,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Payment In / Advance")
                    }
                }
                item(key = "manage") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::openEdit) { Text("Edit details") }
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Delete customer", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item(key = "orders") { CustomerOrders(detail) }
                item(key = "payments") { CustomerPayments(detail) }
            }
        }
    }

    if (state.payOpen && detail != null) {
        PartyPaymentSheet(
            title = "Pay ${detail.customer.name}",
            owedCents = detail.balanceCents,
            wallets = state.wallets,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closePay,
            onPay = viewModel::pay,
        )
    }

    if (state.editOpen && detail != null) {
        PartyEditSheet(
            title = "Edit ${detail.customer.name}",
            initial = NewParty(
                name = detail.customer.name,
                phone = detail.customer.phone,
                address = detail.customer.address,
                note = detail.customer.note,
            ),
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeEdit,
            onSave = viewModel::saveEdit,
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this customer?",
            message = "Customers with orders cannot be deleted — those orders need their history. This only removes the contact and its payments.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun CustomerHeader(detail: CustomerDetail) {
    Column {
        StatGrid(
            items = listOf(
                StatItem(
                    "Balance",
                    money(detail.balanceCents),
                    if (detail.balanceCents > 0) "still owed" else "settled",
                    if (detail.balanceCents > 0) Tone.WARNING else Tone.SUCCESS,
                ),
                StatItem(
                    "Overdue 30+",
                    money(detail.overdueCents),
                    if (detail.overdueCents > 0) "follow up" else "nothing overdue",
                    if (detail.overdueCents > 0) Tone.DANGER else Tone.NEUTRAL,
                ),
                StatItem("Paid to date", money(detail.paidCents), "advance + payments"),
                StatItem("Available advance", money(detail.advanceBalanceCents), "credit for next orders"),
            ),
        )
        Spacer(Modifier.height(10.dp))
        SectionCard(
            title = "Contact",
            action = { CopyIconButton(listOf(detail.customer.name, detail.customer.phone, detail.customer.address).filter { it.isNotBlank() }.joinToString("\n"), "Customer info") },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(detail.customer.phone.ifBlank { "No phone" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (detail.customer.phone.isNotBlank()) CopyIconButton(detail.customer.phone, "Phone")
            }
            if (detail.customer.address.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(detail.customer.address, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    CopyIconButton(detail.customer.address, "Address")
                }
            }
            if (detail.customer.note.isNotBlank()) {
                Text(
                    detail.customer.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CustomerOrders(detail: CustomerDetail) {
    SectionCard(title = "Orders") {
        if (detail.sales.isEmpty()) {
            EmptyState("No orders for this customer yet.")
        } else {
            detail.sales.forEachIndexed { index, sale ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${sale.orderLabel} · ${formatDate(sale.createdAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            CopyIconButton(sale.orderLabel, "Order ID")
                        }
                        Text(
                            (sale.items.take(2).joinToString(", ") { "${it.name} × ${it.qty}" })
                                .ifBlank { sale.deliveryMethod.ifBlank { "Order" } },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(sale.totalCents), style = MaterialTheme.typography.titleSmall)
                        when {
                            sale.isReversed -> StatusChip("Reversed", Tone.DANGER)
                            sale.outstandingCents > 0 -> StatusChip(money(sale.outstandingCents), Tone.WARNING)
                            else -> StatusChip("Paid", Tone.SUCCESS)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerPayments(detail: CustomerDetail) {
    SectionCard(title = "Payments") {
        if (detail.payments.isEmpty()) {
            EmptyState("No payments recorded yet.")
        } else {
            detail.payments.forEachIndexed { index, payment ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${payment.id} · ${formatDateTime(payment.createdAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                modifier = Modifier.weight(1f))
                            CopyIconButton(payment.id, "Payment In ID")
                        }
                        Text(
                            payment.method.replaceFirstChar { it.uppercase() } +
                                if (payment.note.isNotBlank()) " · ${payment.note}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(money(payment.amountCents), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Credit total ${money(detail.creditTotalCents)} · payments are applied to the oldest order first.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
