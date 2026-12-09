package com.gammaerp.android.ui.products

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.rememberCoroutineScope
import com.gammaerp.android.data.local.ShopFiles
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.Movement
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.ProductInput
import com.gammaerp.android.data.ProductVariantInput
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.components.AmountField
import com.gammaerp.android.ui.components.CountField
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.FieldLabel
import com.gammaerp.android.ui.components.FormSheet
import com.gammaerp.android.ui.components.CopyIconButton
import com.gammaerp.android.ui.components.KeyValueRow
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.PrimaryFab
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.components.pressScale

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun ProductsScreen(
    viewModel: ProductsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }


    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        viewModel.clearNotice()
    }

    ScreenScaffold(
        title = "Products",
        snackbarHostState = snackbar,
        floatingActionButton = { PrimaryFab("New product", viewModel::openCreate) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search name, SKU or category") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                )
            }
            item(key = "filters") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("ACTIVE" to "Active", "INACTIVE" to "Inactive", "ALL" to "All").forEach { (value, label) ->
                        FilterChip(
                            selected = state.statusFilter == value,
                            onClick = { viewModel.setStatusFilter(value) },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(
                        selected = state.showLowOnly,
                        onClick = viewModel::toggleLowOnly,
                        label = {
                            Text(
                                if (state.lowStockCount > 0) "Low · ${state.lowStockCount}" else "Low",
                            )
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        quantityLabel(state.visible.size, "product"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            if (state.error != null) {
                item(key = "error") { ErrorState(state.error ?: "", viewModel::load) }
            }
            if (state.loading && state.products.isEmpty()) {
                item(key = "loading") { LoadingState() }
            }
            if (!state.loading && state.visible.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "No products",
                        body = "Add your first product with the + button.",
                    )
                }
            }

            items(state.visible, key = { it.id }) { product ->
                ProductCard(
                    product = product,
                    onClick = { viewModel.openDetail(product) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (state.editorOpen) {
        ProductEditor(
            product = state.editing,
            busy = state.busy,
            formError = state.formError,
            onDismiss = viewModel::closeEditor,
            onSave = viewModel::save,
        )
    }

    state.detail?.let { product ->
        ProductDetailSheet(
            product = product,
            movements = state.movements,
            movementsLoading = state.movementsLoading,
            onDismiss = viewModel::closeDetail,
            onEdit = { viewModel.openEdit(product) },
            onAdjust = viewModel::openStock,
        )
    }

    state.stockTarget?.let { product ->
        if (state.stockOpen) {
            StockSheet(
                product = product,
                busy = state.busy,
                formError = state.formError,
                onDismiss = viewModel::closeStock,
                onAdjust = viewModel::adjustStock,
            )
        }
    }
}

@Composable
private fun ProductCard(product: Product, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth().pressScale(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val firstImage = product.imageUri.split(',').firstOrNull()?.trim().orEmpty()
            if (firstImage.isNotBlank()) {
                ProductThumbnail(firstImage, Modifier.size(48.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        product.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!product.active) {
                        Spacer(Modifier.width(6.dp))
                        StatusChip("Inactive", Tone.NEUTRAL)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (listOf(product.sku, product.category).filter { it.isNotBlank() } + if (product.variants.isNotEmpty()) listOf("${product.variants.size} variants") else emptyList()).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (product.sku.isNotBlank()) CopyIconButton(product.sku, "SKU")
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(money(product.priceCents), style = MaterialTheme.typography.titleSmall)
                when {
                    product.stock <= 0 -> StatusChip("Out of stock", Tone.DANGER)
                    product.isLow -> StatusChip("${product.stock} left", Tone.WARNING)
                    else -> Text(
                        "${product.stock} in stock",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductDetailSheet(
    product: Product,
    movements: List<Movement>,
    movementsLoading: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onAdjust: () -> Unit,
) {
    FormSheet(
        title = product.name,
        onDismiss = onDismiss,
        primaryLabel = "Adjust stock",
        onPrimary = onAdjust,
    ) {
        SectionCard {
            KeyValueRow("Selling price", money(product.priceCents), emphasize = true)
            KeyValueRow("Cost price", money(product.costCents))
            KeyValueRow("In stock", product.stock.toString(), emphasize = true)
            KeyValueRow("Low-stock alert at", product.lowStock.toString())
            KeyValueRow("Status", if (product.active) "Active" else "Inactive", emphasize = true, valueColor = if (product.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            KeyValueRow("Margin per unit", money(product.priceCents - product.costCents))
        }
        val images = product.imageUri.split(',').map { it.trim() }.filter { it.isNotBlank() }
        if (images.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SectionCard(title = "Photos") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    images.forEach { uri ->
                        ProductThumbnail(uri, Modifier.size(72.dp))
                    }
                }
            }
        }
        if (product.variants.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SectionCard(title = "Variants") {
                product.variants.forEach { variant ->
                    Text(variant.label, style = MaterialTheme.typography.titleSmall)
                    Text(listOf(variant.sku, variant.attributes, "${variant.stock} in stock").filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onEdit) { Text("Edit details") }
        }
        Spacer(Modifier.height(8.dp))
        SectionCard(title = "Recent stock movements") {
            if (movementsLoading && movements.isEmpty()) {
                LoadingState("Loading movements…")
            } else if (movements.isEmpty()) {
                EmptyState("No stock movements recorded.")
            } else {
                movements.forEachIndexed { index, movement ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                movement.reason.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                formatDateTime(movement.createdAt) +
                                    if (movement.supplier.isNotBlank()) " · ${movement.supplier}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            (if (movement.qtyDelta > 0) "+" else "") + movement.qtyDelta,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (movement.qtyDelta >= 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductEditor(
    product: Product?,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (ProductInput) -> Unit,
) {
    var name by remember(product) { mutableStateOf(product?.name.orEmpty()) }
    var sku by remember(product) { mutableStateOf(product?.sku.orEmpty()) }
    var category by remember(product) { mutableStateOf(product?.category.orEmpty()) }
    var price by remember(product) {
        mutableStateOf(product?.let { if (it.priceCents > 0) plainAmount(it.priceCents) else "" } ?: "")
    }
    var cost by remember(product) {
        mutableStateOf(product?.let { if (it.costCents > 0) plainAmount(it.costCents) else "" } ?: "")
    }
    var lowStock by remember(product) { mutableStateOf((product?.lowStock ?: 5).toString()) }
    var openingStock by remember(product) { mutableStateOf("") }
    var active by remember(product) { mutableStateOf(product?.active ?: true) }
    var imageUris = remember(product) { mutableStateListOf<String>().apply { product?.imageUri?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.forEach { add(it) } } }
    val variants = remember(product) { mutableStateListOf<VariantDraft>().apply { product?.variants?.forEach { add(VariantDraft(it.label, it.sku, it.stock.toString(), it.attributes, it.id)) } } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The picture is copied into the shop folder right away: a content:// pointer
    // only resolves on this phone and dies with the picker's permission.
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            uris.forEach { uri ->
                val name = runCatching {
                    withContext(Dispatchers.IO) { ShopFiles.importPhoto(context, uri) }
                }.getOrNull() ?: return@forEach
                if (imageUris.none { it == name }) imageUris.add(name)
            }
        }
    }

    FormSheet(
        title = if (product == null) "New product" else "Edit product",
        onDismiss = onDismiss,
        primaryLabel = "Save product",
        onPrimary = {
            onSave(
                ProductInput(
                    name = name.trim(),
                    sku = sku.trim(),
                    category = category.trim(),
                    priceCents = parseAmount(price) ?: 0,
                    costCents = parseAmount(cost) ?: 0,
                    lowStock = lowStock.toIntOrNull() ?: 5,
                    active = active,
                    openingStock = openingStock.toIntOrNull() ?: 0,
                    imageUri = imageUris.joinToString(","),
                    variants = variants.map { ProductVariantInput(it.label, it.sku, it.stock.toIntOrNull() ?: 0, it.attributes, it.id) },
                ),
            )
        },
        primaryEnabled = name.isNotBlank(),
        busy = busy,
    ) {
        Column {
            if (imageUris.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    imageUris.forEachIndexed { index, uri ->
                        Box {
                            ProductThumbnail(uri, Modifier.size(72.dp))
                            TextButton(onClick = { imageUris.removeAt(index) }, modifier = Modifier.align(Alignment.TopEnd)) { Text("×") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            TextButton(onClick = { imagePicker.launch("image/*") }) { Text(if (imageUris.isEmpty()) "Add product photos" else "Add more photos") }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = sku,
                onValueChange = { sku = it },
                label = { Text("SKU") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("Category") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        AmountField(label = "Selling price", value = price, onValueChange = { price = it })
        Spacer(Modifier.height(10.dp))
        AmountField(label = "Cost price", value = cost, onValueChange = { cost = it })
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Variants", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { variants += VariantDraft() }) { Text("Add variant") }
        }
        variants.forEachIndexed { index, variant ->
            SectionCard {
                OutlinedTextField(variant.label, { variants[index] = variant.copy(label = it) }, label = { Text("Variant (e.g. Red / Large)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(variant.sku, { variants[index] = variant.copy(sku = it) }, label = { Text("SKU") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(variant.stock, { variants[index] = variant.copy(stock = it.filter(Char::isDigit)) }, label = { Text("Stock") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(variant.attributes, { variants[index] = variant.copy(attributes = it) }, label = { Text("Attributes") }, placeholder = { Text("Color: Red, Size: L") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { variants.removeAt(index) }) { Text("Remove variant") }
            }
        }
        Spacer(Modifier.height(10.dp))
        CountField(
            label = "Low-stock alert at",
            value = lowStock,
            onValueChange = { lowStock = it },
        )
        if (product == null) {
            Spacer(Modifier.height(10.dp))
            CountField(
                label = "Opening stock",
                value = openingStock,
                onValueChange = { openingStock = it },
                hint = "Optional — recorded as a stock movement.",
            )
        } else {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Active", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Inactive products stay out of the sell screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = active, onCheckedChange = { active = it })
            }
        }
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                formError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private data class VariantDraft(val label: String = "", val sku: String = "", val stock: String = "0", val attributes: String = "", val id: Int? = null)

/**
 * Decoded off the UI thread and kept in a small cache: decoding a camera photo
 * during a scroll is what made the product list stutter on real phones.
 */
private val thumbnailCache = object : LruCache<String, ImageBitmap>(24) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/**
 * A managed file name is read from the shop's own photo folder; a legacy
 * `content://` value still resolves while the picker's permission lasts.
 */
private fun decodeThumbnail(context: Context, ref: String, maxPx: Int): ImageBitmap? = runCatching {
    val managed = ShopFiles.isManaged(ref)
    val uri = if (managed) null else Uri.parse(ref)
    val open: () -> java.io.InputStream? = {
        if (managed) {
            ShopFiles.photo(context, ref).takeIf { it.isFile }?.inputStream()
        } else {
            uri?.let { context.contentResolver.openInputStream(it) }
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxPx || bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    bitmap.asImageBitmap()
}.getOrNull()

@Composable
private fun ProductThumbnail(uri: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(initialValue = thumbnailCache.get(uri), key1 = uri) {
        if (value != null) return@produceState
        val decoded = withContext(Dispatchers.IO) { decodeThumbnail(context, uri, 160) }
        if (decoded != null) thumbnailCache.put(uri, decoded)
        value = decoded
    }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun StockSheet(
    product: Product,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onAdjust: (Int, Long?, String, String) -> Unit,
) {
    var addMode by remember { mutableStateOf(true) }
    var count by remember { mutableStateOf("") }
    var unitCost by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val units = count.toIntOrNull() ?: 0

    FormSheet(
        title = "Stock · ${product.name}",
        onDismiss = onDismiss,
        primaryLabel = if (addMode) "Add stock" else "Remove stock",
        onPrimary = {
            onAdjust(
                if (addMode) units else -units,
                parseAmount(unitCost),
                supplier.trim(),
                note.trim(),
            )
        },
        primaryEnabled = units > 0 && (addMode || units <= product.stock),
        busy = busy,
    ) {
        Text(
            "Currently ${product.stock} in stock at ${money(product.costCents)} cost.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        FieldLabel("Movement")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = addMode, onClick = { addMode = true }, label = { Text("Add") })
            FilterChip(selected = !addMode, onClick = { addMode = false }, label = { Text("Remove") })
        }
        Spacer(Modifier.height(10.dp))
        CountField(label = "Units", value = count, onValueChange = { count = it })
        Spacer(Modifier.height(10.dp))
        AmountField(
            label = "Cost per unit",
            value = unitCost,
            onValueChange = { unitCost = it },
            hint = "Optional — updates the product cost.",
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = supplier,
            onValueChange = { supplier = it },
            label = { Text("Supplier") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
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
            "New stock level: ${(product.stock + if (addMode) units else -units).coerceAtLeast(0)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (formError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                formError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
