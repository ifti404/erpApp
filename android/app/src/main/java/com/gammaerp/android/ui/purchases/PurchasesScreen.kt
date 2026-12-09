package com.gammaerp.android.ui.purchases

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.local.ProofFiles
import com.gammaerp.android.data.Purchase
import com.gammaerp.android.data.PurchaseLineInput
import com.gammaerp.android.data.Supplier
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.CountField
import com.gammaerp.android.ui.components.FlowPills
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ProofField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.pressScale
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.parties.PartyPaymentSheet

@Composable
fun PurchasesScreen(
    viewModel: PurchasesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Purchases",
        snackbarHostState = snackbar,
        floatingActionButton = {
            PrimaryFab("New purchase", viewModel::openCreate)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            if (state.loading && state.page.purchases.isEmpty()) {
                item(key = "loading") { LoadingState("Loading purchases…") }
            }
            item(key = "stats") {
                StatGrid(
                    items = listOf(
                        StatItem(
                            "Purchases",
                            money(state.page.totalCents),
                            quantityLabel(state.page.count, "record"),
                        ),
                        StatItem(
                            "Owed to suppliers",
                            money(state.page.dueCents),
                            quantityLabel(state.suppliers.size, "supplier"),
                            if (state.page.dueCents > 0) Tone.WARNING else Tone.NEUTRAL,
                        ),
                    ),
                )
            }
            item(key = "records-head") {
                Text(
                    "Purchase records",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (!state.loading && state.page.purchases.isEmpty()) {
                item(key = "empty") {
                    EmptyState("No purchases yet", "Record one to add stock.")
                }
            }
            items(state.page.purchases, key = { it.id }) { purchase ->
                PurchaseCard(purchase, onClick = { viewModel.openDetail(purchase) })
            }
        }
    }

    if (state.createOpen) {
        PurchaseSheet(
            products = state.products,
            suppliers = state.suppliers,
            wallets = state.wallets,
            initialLines = state.initialLines,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeCreate,
            onSave = viewModel::createPurchase,
        )
    }

    if (state.supplierOpen) {
        SupplierFormSheet(
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeSupplierForm,
            onSave = viewModel::createSupplier,
        )
    }

    state.detail?.let { purchase ->
        PurchaseDetailSheet(
            purchase = purchase,
            onEdit = { viewModel.openEdit(purchase) },
            onDismiss = viewModel::closeDetail,
        )
    }

    state.editing?.let { purchase ->
        PurchaseEditSheet(
            purchase = purchase,
            wallets = state.wallets,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeEdit,
            onSave = viewModel::update,
        )
    }

    state.payTarget?.let { supplier ->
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
}

@Composable
private fun PurchaseCard(purchase: Purchase, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().pressScale(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    purchase.id,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                CopyIconButton(purchase.id, "Purchase ID")
                Spacer(Modifier.weight(1f))
                Text(
                    formatDateTime(purchase.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        purchase.supplierName.ifBlank { "Supplier not recorded" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        purchase.items.joinToString(", ") { "${it.name} × ${it.qty}" }
                            .ifBlank { "No items stored" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (purchase.dueCents > 0) {
                        StatusChip("${money(purchase.dueCents)} owed", Tone.WARNING)
                    } else {
                        StatusChip("Paid", Tone.SUCCESS)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (purchase.dueCents > 0) {
                        "Paid ${money(purchase.paidCents)} of ${money(purchase.totalCents)}"
                    } else {
                        "Paid in full"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(money(purchase.totalCents), style = MaterialTheme.typography.titleMedium)
            }
            FlowPills(
                accountName = purchase.accountName,
                channelName = purchase.channelName,
                chargeCents = purchase.chargeCents,
            )
            if (purchase.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    purchase.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (purchase.proofPath.isNotBlank()) {
                TextButton(onClick = {
                    if (!ProofFiles.openFirst(context, purchase.proofPath)) {
                        Toast.makeText(context, "No app on this phone can open that proof.", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text(ProofFiles.summary(purchase.proofPath))
                }
            }
        }
    }
}

@Composable
private fun PurchaseSheet(
    products: List<Product>,
    suppliers: List<Supplier>,
    wallets: WalletData,
    initialLines: List<DraftLine>,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (List<PurchaseLineInput>, Long, String, Int?, NewParty?, Long, Long, Int?, Int?, String, String) -> Unit,
) {
    var existingSupplier by remember { mutableStateOf(true) }
    var supplier by remember { mutableStateOf<Supplier?>(suppliers.firstOrNull()) }
    var newSupplierName by remember { mutableStateOf("") }
    var newSupplierPhone by remember { mutableStateOf("") }
    var lines by remember(initialLines) { mutableStateOf(initialLines) }
    var product by remember { mutableStateOf<Product?>(null) }
    var qty by remember { mutableStateOf("1") }
    var unitCost by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }
    var accountId by remember { mutableStateOf<Int?>(wallets.accounts.firstOrNull()?.id) }
    var channelId by remember { mutableStateOf<Int?>(null) }
    var proof by remember { mutableStateOf("") }

    val subtotal = lines.sumOf { it.qty * it.unitCostCents }
    val discountCents = (parseAmount(discount) ?: 0L).coerceIn(0L, subtotal)
    val chargeCents = parseAmount(charge) ?: 0L
    val total = subtotal - discountCents + chargeCents
    val paidCents = if (paid.isBlank()) total else (parseAmount(paid) ?: 0L).coerceIn(0L, total)
    val due = total - paidCents

    FormSheet(
        title = "New purchase",
        onDismiss = onDismiss,
        primaryLabel = "Record · ${money(total)}",
        onPrimary = {
            onSave(
                lines.map { PurchaseLineInput(it.productId, it.qty, it.unitCostCents) },
                paidCents,
                note.trim(),
                if (existingSupplier) supplier?.id else null,
                if (existingSupplier) null else NewParty(newSupplierName.trim(), newSupplierPhone.trim()),
                discountCents,
                chargeCents,
                accountId,
                channelId,
                createdAt,
                proof,
            )
        },
        primaryEnabled = lines.isNotEmpty(),
        busy = busy,
    ) {
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        FieldLabel("Supplier")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = existingSupplier,
                onClick = { existingSupplier = true },
                label = { Text("Existing") },
            )
            FilterChip(
                selected = !existingSupplier,
                onClick = { existingSupplier = false },
                label = { Text("New supplier") },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (existingSupplier) {
            if (suppliers.isEmpty()) {
                Text(
                    "No suppliers yet — switch to New supplier.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                DropdownField(
                    label = "Supplier",
                    options = suppliers,
                    selected = supplier,
                    optionLabel = { it.name },
                    onSelect = { supplier = it },
                )
            }
        } else {
            OutlinedTextField(
                value = newSupplierName,
                onValueChange = { newSupplierName = it },
                label = { Text("Supplier name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = newSupplierPhone,
                onValueChange = { newSupplierPhone = it },
                label = { Text("Supplier phone") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(14.dp))
        FieldLabel("Add products")
        DropdownField(
            label = "Product",
            options = products,
            selected = product,
            optionLabel = { "${it.name} · ${money(it.costCents)} cost" },
            onSelect = {
                product = it
                unitCost = if (it.costCents > 0) plainAmount(it.costCents) else ""
            },
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CountField(
                label = "Units",
                value = qty,
                onValueChange = { qty = it },
                modifier = Modifier.weight(1f),
            )
            AmountField(
                label = "Cost per unit",
                value = unitCost,
                onValueChange = { unitCost = it },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val picked = product ?: return@Button
                val units = qty.toIntOrNull() ?: 0
                if (units <= 0) return@Button
                val cost = parseAmount(unitCost) ?: picked.costCents
                lines = lines.filterNot { it.productId == picked.id } +
                    DraftLine(picked.id, picked.name, units, cost)
                product = null
                qty = "1"
                unitCost = ""
            },
            enabled = product != null && (qty.toIntOrNull() ?: 0) > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Add to purchase")
        }

        Spacer(Modifier.height(10.dp))
        if (lines.isEmpty()) {
            EmptyState("No products added yet.")
        } else {
            lines.forEach { line ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(line.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${line.qty} × ${money(line.unitCostCents)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(money(line.qty * line.unitCostCents), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { lines = lines.filterNot { it.productId == line.productId } }) {
                        Text("Remove")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }

        Spacer(Modifier.height(12.dp))
        AmountField(
            label = "Paid now",
            value = paid,
            onValueChange = { paid = it },
            hint = "Leave blank if you paid in full.",
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmountField(
                label = "Discount",
                value = discount,
                onValueChange = { discount = it },
                modifier = Modifier.weight(1f),
            )
            AmountField(
                label = "Extra charge",
                value = charge,
                onValueChange = { charge = it },
                modifier = Modifier.weight(1f),
            )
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
            accountLabel = "Paid from",
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        ProofField(value = proof, onPicked = { proof = it }, onCleared = { proof = "" })
        Spacer(Modifier.height(12.dp))
        KeyValueRow("Items", money(subtotal))
        if (discountCents > 0) KeyValueRow("Discount", "− ${money(discountCents)}")
        if (chargeCents > 0) KeyValueRow("Extra charge", "+ ${money(chargeCents)}")
        KeyValueRow("Total", money(total), emphasize = true)
        KeyValueRow("Paid now", money(paidCents))
        if (due > 0) {
            KeyValueRow("Owed to supplier", money(due), emphasize = true, valueColor = MaterialTheme.colorScheme.error)
        }
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PurchaseDetailSheet(
    purchase: Purchase,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val subtotal = purchase.items.sumOf { it.lineTotalCents }
    FormSheet(
        title = "Purchase ${purchase.id}",
        onDismiss = onDismiss,
        primaryLabel = "Edit purchase",
        onPrimary = onEdit,
    ) {
        Text(formatDateTime(purchase.createdAt), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        KeyValueRow("Supplier", purchase.supplierName.ifBlank { "None" })
        Spacer(Modifier.height(4.dp))
        Text("Items", style = MaterialTheme.typography.titleSmall)
        purchase.items.forEach { item ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${item.qty} × ${money(item.unitCostCents)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(money(item.lineTotalCents), style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        Spacer(Modifier.height(8.dp))
        KeyValueRow("Items", money(subtotal))
        if (purchase.discountCents > 0) KeyValueRow("Discount", "− ${money(purchase.discountCents)}")
        if (purchase.chargeCents > 0) KeyValueRow("Extra charge", "+ ${money(purchase.chargeCents)}")
        KeyValueRow("Total", money(purchase.totalCents), emphasize = true)
        KeyValueRow("Paid", money(purchase.paidCents))
        if (purchase.dueCents > 0) {
            KeyValueRow("Owed to supplier", money(purchase.dueCents), emphasize = true, valueColor = MaterialTheme.colorScheme.error)
        }
        KeyValueRow("Paid from", purchase.accountName.ifBlank { "Not selected" })
        if (purchase.channelName.isNotBlank()) KeyValueRow("Channel", purchase.channelName)
        if (purchase.note.isNotBlank()) KeyValueRow("Note", purchase.note)
        if (purchase.proofPath.isNotBlank()) {
            TextButton(onClick = {
                if (!ProofFiles.openFirst(context, purchase.proofPath)) {
                    Toast.makeText(context, "No app on this phone can open that proof.", Toast.LENGTH_SHORT).show()
                }
            }) { Text(ProofFiles.summary(purchase.proofPath)) }
        }
    }
}

/**
 * Corrects what was paid, the note and the date. The item lines stay fixed
 * because the stock already moved with them; use a stock adjustment instead.
 */
@Composable
private fun PurchaseEditSheet(
    purchase: Purchase,
    wallets: WalletData,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (Long, String, Long, Long, Int?, Int?, String, String) -> Unit,
) {
    var paid by remember(purchase) {
        mutableStateOf(if (purchase.paidCents > 0) plainAmount(purchase.paidCents) else "")
    }
    var note by remember(purchase) { mutableStateOf(purchase.note) }
    var discount by remember(purchase) {
        mutableStateOf(if (purchase.discountCents > 0) plainAmount(purchase.discountCents) else "")
    }
    var charge by remember(purchase) {
        mutableStateOf(if (purchase.chargeCents > 0) plainAmount(purchase.chargeCents) else "")
    }
    var createdAt by remember(purchase) { mutableStateOf(purchase.createdAt) }
    var accountId by remember(purchase, wallets) {
        mutableStateOf(wallets.accounts.firstOrNull { it.name == purchase.accountName }?.id)
    }
    var channelId by remember(purchase, wallets) {
        mutableStateOf(
            wallets.channelsFor(wallets.accounts.firstOrNull { it.name == purchase.accountName }?.id)
                .firstOrNull { it.name == purchase.channelName }?.id,
        )
    }
    var proof by remember(purchase) { mutableStateOf(purchase.proofPath) }

    val subtotal = purchase.items.sumOf { it.lineTotalCents }
    val discountCents = (parseAmount(discount) ?: 0L).coerceIn(0L, subtotal)
    val chargeCents = parseAmount(charge) ?: 0L
    val total = subtotal - discountCents + chargeCents
    val paidCents = (parseAmount(paid) ?: 0L).coerceIn(0L, total)

    FormSheet(
        title = "Edit ${purchase.id}",
        onDismiss = onDismiss,
        primaryLabel = "Save purchase",
        onPrimary = {
            onSave(paidCents, note.trim(), discountCents, chargeCents, accountId, channelId, createdAt, proof)
        },
        primaryEnabled = !busy,
        busy = busy,
    ) {
        Text(
            "Items stay as recorded. Change stock with a stock adjustment on the product.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(12.dp))
        AmountField(
            label = "Paid now",
            value = paid,
            onValueChange = { paid = it },
            hint = "How much of this purchase was paid.",
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmountField(
                label = "Discount",
                value = discount,
                onValueChange = { discount = it },
                modifier = Modifier.weight(1f),
            )
            AmountField(
                label = "Extra charge",
                value = charge,
                onValueChange = { charge = it },
                modifier = Modifier.weight(1f),
            )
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
            accountLabel = "Paid from",
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        ProofField(value = proof, onPicked = { proof = it }, onCleared = { proof = "" })
        Spacer(Modifier.height(12.dp))
        KeyValueRow("Items", money(subtotal))
        KeyValueRow("Total", money(total), emphasize = true)
        KeyValueRow("Paid", money(paidCents))
        if (total - paidCents > 0) {
            KeyValueRow("Owed to supplier", money(total - paidCents), valueColor = MaterialTheme.colorScheme.error)
        }
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SupplierFormSheet(
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (NewParty) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }

    FormSheet(
        title = "New supplier",
        onDismiss = onDismiss,
        primaryLabel = "Save supplier",
        onPrimary = { onSave(NewParty(name.trim(), phone.trim(), address.trim())) },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("Phone") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
