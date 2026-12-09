package com.gammaerp.android.ui.sell

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Product
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.AccountChannelFields
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.DropdownField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.pressScale
import com.gammaerp.android.ui.components.TransactionDateTimeField
import com.gammaerp.android.ui.components.Tone

@Composable
fun SellScreen(
    onBack: () -> Unit,
    viewModel: SellViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var variantChoice by remember { mutableStateOf<Product?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "New sale",
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            if (state.cart.isNotEmpty()) {
                TextButton(onClick = viewModel::clearCart) { Text("Clear") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                singleLine = true,
                placeholder = { Text("Search name, SKU or category") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        androidx.compose.material3.IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
            )

            if (state.error != null) {
                ErrorState(message = state.error ?: "", onRetry = viewModel::loadProducts)
            }

            if (state.loading && state.products.isEmpty()) {
                LoadingState("Loading products…")
            }

            if (!state.loading && state.visibleProducts.isEmpty()) {
                EmptyState(
                    title = if (state.products.isEmpty()) "No products yet" else "Nothing matches",
                    body = if (state.products.isEmpty()) "Add one from Products." else null,
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.visibleProducts, key = { it.id }) { product ->
                    ProductTile(
                        product = product,
                        inCart = state.cart.filter { it.productId == product.id }.sumOf { it.qty },
                        onClick = { if (product.variants.isEmpty()) viewModel.add(product) else variantChoice = product },
                    )
                }
            }

            if (state.cart.isNotEmpty()) {
                CartBar(
                    units = state.units,
                    subtotalCents = state.subtotalCents,
                    onReview = viewModel::openSheet,
                )
            }
        }
    }

    if (state.sheetOpen) {
        OrderSheet(
            state = state,
            onDismiss = viewModel::closeSheet,
            onQty = viewModel::setQty,
            onPhoneQuery = viewModel::onPhoneQuery,
            onUseMatch = viewModel::usePhoneMatch,
            onDismissMatch = viewModel::dismissPhoneMatch,
            onClearCustomer = viewModel::clearCustomer,
            onAccount = viewModel::setAccount,
            onChannel = viewModel::setChannel,
            onSubmit = viewModel::recordOrder,
        )
    }
    variantChoice?.let { product ->
        AlertDialog(
            onDismissRequest = { variantChoice = null },
            title = { Text("Choose ${product.name} option") },
            text = {
                Column {
                    product.variants.forEach { variant ->
                        TextButton(onClick = { viewModel.add(product, variant); variantChoice = null }, enabled = variant.stock > 0, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${variant.label} · ${variant.sku}")
                                Text("${variant.stock} left")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { variantChoice = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun ProductTile(product: Product, inCart: Int, onClick: () -> Unit) {
    val outOfStock = product.isOutOfStock
    Card(
        onClick = onClick,
        enabled = !outOfStock,
        colors = CardDefaults.cardColors(
            containerColor = if (outOfStock) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        // An out-of-stock tile does nothing when tapped, so it must not react.
        modifier = Modifier.fillMaxWidth().pressScale(if (outOfStock) 1f else 0.97f),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                product.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2,
            )
            Spacer(Modifier.height(4.dp))
            Text(money(product.priceCents), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (product.stock <= 0) {
                    StatusChip("Out", Tone.DANGER)
                } else if (product.isLow) {
                    StatusChip("${product.stock} left", Tone.WARNING)
                } else {
                    Text(
                        "${product.stock} in stock",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (inCart > 0) {
                    StatusChip("$inCart in cart", Tone.SUCCESS)
                }
            }
        }
    }
}

@Composable
private fun CartBar(units: Int, subtotalCents: Long, onReview: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    quantityLabel(units, "item"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(money(subtotalCents), style = MaterialTheme.typography.titleLarge)
            }
            Button(onClick = onReview) { Text("Review order") }
        }
    }
}

@Composable
private fun OrderSheet(
    state: SellUiState,
    onDismiss: () -> Unit,
    onQty: (Int, Int?, Int) -> Unit,
    onPhoneQuery: (String) -> Unit,
    onUseMatch: () -> Unit,
    onDismissMatch: () -> Unit,
    onClearCustomer: () -> Unit,
    onAccount: (Int?) -> Unit,
    onChannel: (Int?) -> Unit,
    onSubmit: (String, Long, Long, Long, Long, String, NewParty, String) -> Unit,
) {
    val methods = state.deliveryMethods
    // Courier methods first: that is what most shops hand over with.
    val ordered = methods.sortedByDescending { it.isCourier }
    var delivery by remember(methods) { mutableStateOf(ordered.firstOrNull()?.name.orEmpty()) }
    var discount by remember { mutableStateOf("") }
    var deliveryCharge by remember { mutableStateOf("") }
    var advance by remember { mutableStateOf("") }
    var codText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newAddress by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(java.time.Instant.now().toString()) }

    LaunchedEffect(state.selectedCustomer?.id, state.phoneQuery) {
        val match = state.selectedCustomer
        if (match != null) {
            newName = match.name
            newPhone = match.phone
            newAddress = match.address
        } else if (state.phoneQuery.isNotBlank()) newPhone = state.phoneQuery
    }

    val subtotal = state.subtotalCents
    val discountCents = (parseAmount(discount) ?: 0L).coerceIn(0L, subtotal)
    val deliveryChargeCents = parseAmount(deliveryCharge) ?: 0L
    val total = subtotal - discountCents + deliveryChargeCents
    val advanceCents = (parseAmount(advance) ?: 0L).coerceIn(0L, total)
    val defaultCod = (total - advanceCents).coerceAtLeast(0)
    // COD may be typed above the total: the courier just collects that much cash.
    val codCents = if (codText.isBlank()) defaultCod else (parseAmount(codText) ?: 0L)
    val dueCents = (total - advanceCents - codCents).coerceAtLeast(0)
    val collectedAboveTotal = (advanceCents + codCents - total).coerceAtLeast(0)

    FormSheet(
        title = "Current order",
        onDismiss = onDismiss,
        primaryLabel = "Record · ${money(total)}",
        onPrimary = {
            onSubmit(
                delivery,
                discountCents,
                deliveryChargeCents,
                advanceCents,
                codCents,
                note.trim(),
                NewParty(newName.trim(), newPhone.trim(), newAddress.trim()),
                createdAt,
            )
        },
        primaryEnabled = state.cart.isNotEmpty(),
        busy = state.busy,
    ) {
        state.cart.forEach { line ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        line.name + line.variantLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${money(line.priceCents)} each" +
                            if (line.qty >= line.stock) " · only ${line.stock} in stock" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { onQty(line.productId, line.variantId, line.qty - 1) }) {
                        Icon(Icons.Filled.Remove, contentDescription = "Remove one ${line.name}")
                    }
                    Text(
                        line.qty.toString(),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                    FilledTonalIconButton(
                        onClick = { onQty(line.productId, line.variantId, line.qty + 1) },
                        enabled = line.qty < line.stock,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add one ${line.name}")
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    money(line.priceCents * line.qty),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.width(72.dp),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }

        Spacer(Modifier.height(14.dp))
        TransactionDateTimeField(createdAt, onChange = { createdAt = it })
        Spacer(Modifier.height(10.dp))
        FieldLabel("Customer")
        OutlinedTextField(
            value = newPhone,
            onValueChange = { value -> newPhone = value; onPhoneQuery(value) },
            label = { Text("Phone number") },
            placeholder = { Text("01XXXXXXXXX") },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        state.phoneMatch?.let { match ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Use this customer?", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${match.name} · ${match.phone}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        TextButton(onClick = onUseMatch) { Text("Use this customer") }
                        TextButton(onClick = onDismissMatch) { Text("Someone else") }
                    }
                }
            }
        }
            if (state.searchingPhone) {
                Text(
                    "Looking for that number…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Customer name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newAddress,
            onValueChange = { newAddress = it },
            label = { Text("Address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))
        DropdownField(
            label = "Delivery method",
            options = ordered.map { it.name },
            selected = delivery.takeIf { it.isNotBlank() },
            optionLabel = { name ->
                val method = ordered.firstOrNull { it.name == name }
                if (method == null || method.isCourier) name else "$name · ${method.group}"
            },
            onSelect = { delivery = it },
            placeholder = "Choose",
        )
        val method = ordered.firstOrNull { it.name == delivery }
        val courier = method?.isCourier ?: true
        val collectedNow = advanceCents > 0 || advanceCents + codCents >= total
        // A courier order is settled at payout; anything handed over at the counter
        // has to say which account received the money.
        if (!courier || collectedNow || advanceCents > 0) {
            Spacer(Modifier.height(14.dp))
            AccountChannelFields(
                wallets = state.wallets,
                accountId = state.accountId,
                channelId = state.channelId,
                onAccount = onAccount,
                onChannel = onChannel,
                accountLabel = if (courier) "Advance received into" else "Money received into",
            )
        }

        Spacer(Modifier.height(12.dp))
        AmountField(label = "Discount", value = discount, onValueChange = { discount = it })
        Spacer(Modifier.height(10.dp))
        AmountField(
            label = "Delivery charge",
            value = deliveryCharge,
            onValueChange = { deliveryCharge = it },
        )
        Spacer(Modifier.height(10.dp))
        AmountField(
            label = "Advance paid",
            value = advance,
            onValueChange = { advance = it },
            hint = "Leave blank if nothing was paid up front.",
        )
        Spacer(Modifier.height(10.dp))
        AmountField(
            label = "Cash on delivery",
            value = codText,
            onValueChange = { codText = it },
            placeholder = plainAmount(defaultCod),
            hint = "Defaults to everything still unpaid. It can be more than the total.",
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))
        KeyValueRow("Subtotal", money(subtotal))
        if (discountCents > 0) KeyValueRow("Discount", "− ${money(discountCents)}")
        if (deliveryChargeCents > 0) KeyValueRow("Delivery charge", "+ ${money(deliveryChargeCents)}")
        KeyValueRow("Total", money(total), emphasize = true)
        KeyValueRow("Advance", money(advanceCents))
        KeyValueRow("Cash on delivery", money(codCents))
        if (collectedAboveTotal > 0) {
            KeyValueRow("Collected above total", money(collectedAboveTotal))
        }
        if (dueCents > 0) {
            KeyValueRow(
                "Left unpaid",
                money(dueCents),
                emphasize = true,
                valueColor = MaterialTheme.colorScheme.error,
            )
        }

        if (state.formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.formError ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}
