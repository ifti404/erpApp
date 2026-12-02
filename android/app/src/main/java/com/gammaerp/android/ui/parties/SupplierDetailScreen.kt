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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Purchase
import com.gammaerp.android.data.Supplier
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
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

@Composable
fun SupplierDetailScreen(
    onBack: () -> Unit,
    viewModel: SupplierDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val supplier = state.supplier
    ScreenScaffold(
        title = supplier?.name ?: "Supplier",
        onBack = onBack,
        snackbarHostState = snackbar,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            if (supplier == null) {
                if (state.loading) item(key = "loading") { LoadingState() }
            } else {
                item(key = "stats") { SupplierHeader(supplier) }
                item(key = "pay") {
                    Button(
                        onClick = viewModel::openPay,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Payment Out / Advance")
                    }
                }
                item(key = "manage") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::openEdit) { Text("Edit details") }
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Delete supplier", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item(key = "purchases") { SupplierPurchases(state.purchases) }
            }
        }
    }

    if (state.payOpen && supplier != null) {
        PartyPaymentSheet(
            title = "Pay ${supplier.name}",
            owedCents = supplier.owedCents,
            wallets = state.wallets,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closePay,
            onPay = viewModel::pay,
        )
    }

    if (state.editOpen && supplier != null) {
        PartyEditSheet(
            title = "Edit ${supplier.name}",
            initial = NewParty(
                name = supplier.name,
                phone = supplier.phone,
                address = supplier.address,
                note = supplier.note,
            ),
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeEdit,
            onSave = viewModel::saveEdit,
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this supplier?",
            message = "Suppliers with purchases cannot be deleted — those records need their history.",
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
private fun SupplierHeader(supplier: Supplier) {
    Column {
        StatGrid(
            items = listOf(
                StatItem(
                    "Owed",
                    money(supplier.owedCents),
                    if (supplier.owedCents > 0) "to pay" else "settled",
                    if (supplier.owedCents > 0) Tone.WARNING else Tone.SUCCESS,
                ),
                StatItem("Purchased", money(supplier.purchasedCents), "${supplier.purchaseCount} orders"),
                StatItem("Paid", money(supplier.paidCents), "including later payments"),
                StatItem("Supplier advance", money(supplier.advanceBalanceCents), "credit for next purchases"),
            ),
        )
        Spacer(Modifier.height(10.dp))
        SectionCard(
            title = "Contact",
            action = { CopyIconButton(listOf(supplier.name, supplier.phone, supplier.address).filter { it.isNotBlank() }.joinToString("\n"), "Supplier info") },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(supplier.phone.ifBlank { "No phone" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (supplier.phone.isNotBlank()) CopyIconButton(supplier.phone, "Phone")
            }
            if (supplier.address.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(supplier.address, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    CopyIconButton(supplier.address, "Address")
                }
            }
            if (supplier.note.isNotBlank()) {
                Text(
                    supplier.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SupplierPurchases(purchases: List<Purchase>) {
    SectionCard(title = "Purchases") {
        if (purchases.isEmpty()) {
            EmptyState("No purchases from this supplier yet.")
        } else {
            purchases.forEachIndexed { index, purchase ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            purchase.items.joinToString(", ") { "${it.name} × ${it.qty}" }.ifBlank { "Purchase" },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            formatDateTime(purchase.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(purchase.totalCents), style = MaterialTheme.typography.titleSmall)
                        if (purchase.dueCents > 0) {
                            StatusChip("${money(purchase.dueCents)} owed", Tone.WARNING)
                        } else {
                            StatusChip("Paid", Tone.SUCCESS)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Later payments settle the oldest purchase first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
