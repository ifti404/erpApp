package com.gammaerp.android.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gammaerp.android.data.DashboardData
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.domain.formatDateTime
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.ui.LocalAppChrome
import com.gammaerp.android.ui.components.EmptyState
import com.gammaerp.android.ui.components.ErrorState
import com.gammaerp.android.ui.components.LoadingState
import com.gammaerp.android.ui.components.ReloadOnResume
import com.gammaerp.android.ui.components.RangeSelector
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard
import com.gammaerp.android.ui.components.StatGrid
import com.gammaerp.android.ui.components.rememberEntranceMemory
import com.gammaerp.android.ui.components.rowPressScale
import com.gammaerp.android.ui.components.sectionAppear
import com.gammaerp.android.ui.components.StatItem
import com.gammaerp.android.ui.components.StatusChip
import com.gammaerp.android.ui.components.Tone
import com.gammaerp.android.ui.navigation.Routes

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun DashboardScreen(
    onNavigate: (String) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ReloadOnResume(viewModel::load)
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showBalances by rememberSaveable { mutableStateOf(false) }
    var showRangePicker by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.syncMessage) {
        val message = state.syncMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearSyncMessage()
    }

    ScreenScaffold(
        title = "Dashboard",
        snackbarHostState = snackbar,
        actions = {
            Surface(
                onClick = { showBalances = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        money(state.wallets.totalBalanceCents),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New") },
            )
        },
    ) { padding ->
        // Hoisted: sections play their entrance once per visit, not per scroll.
        val entrance = rememberEntranceMemory()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "range") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    AssistChip(
                        onClick = { showRangePicker = true },
                        label = { Text(state.range.label, style = MaterialTheme.typography.labelMedium) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }

            item(key = "shared-shop") {
                SharedShopCard(
                    sync = state.sharedShop,
                    syncing = state.syncing,
                    onOpen = { onNavigate(Routes.SYNC) },
                    onSync = viewModel::syncNow,
                    modifier = Modifier.sectionAppear(entrance, "shared-shop"),
                )
            }

            if (state.error != null) {
                item(key = "error") {
                    ErrorState(message = state.error ?: "", onRetry = viewModel::load)
                }
            }

            if (state.data == null) {
                if (state.loading) item(key = "loading") { LoadingState() }
            } else {
                val data = state.data ?: return@LazyColumn
                item(key = "kpis") {
                    DashboardKpis(data, state.range, Modifier.sectionAppear(entrance, "kpis"))
                }
                item(key = "trend") {
                    TrendCard(data, Modifier.sectionAppear(entrance, "trend", 1))
                }
                item(key = "best-sellers") {
                    BestSellersCard(data, Modifier.sectionAppear(entrance, "best-sellers", 2))
                }
                item(key = "low-stock") {
                    LowStockCard(
                        data = data,
                        onPurchase = { onNavigate(Routes.purchases(lowStockDraft = true)) },
                        onManage = { onNavigate(Routes.products()) },
                        modifier = Modifier.sectionAppear(entrance, "low-stock", 3),
                    )
                }
                item(key = "debtors") {
                    DebtorsCard(
                        data = data,
                        onOpenCustomer = { id -> onNavigate(Routes.customer(id)) },
                        modifier = Modifier.sectionAppear(entrance, "debtors", 4),
                    )
                }
            }
        }
    }

    if (showCreate) {
        CreateSheet(
            onDismiss = { showCreate = false },
            onPick = { route ->
                showCreate = false
                onNavigate(route)
            },
        )
    }
    if (showBalances) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { showBalances = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Balances", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                AccountBalancesCard(state.wallets.accounts)
            }
        }
    }
    if (showRangePicker) {
        ModalBottomSheet(onDismissRequest = { showRangePicker = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                Text("Dashboard period", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                RangeSelector(selected = state.range, onSelect = { viewModel.setRange(it); showRangePicker = false }, includeAll = false)
            }
        }
    }
}

@Composable
private fun SharedShopCard(
    sync: com.gammaerp.android.ui.dashboard.SharedShopState,
    syncing: Boolean,
    onOpen: () -> Unit,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = "Shared shop",
        modifier = modifier,
        action = {
            TextButton(onClick = onOpen) {
                Text(if (sync.joined) "Open" else "Set up", style = MaterialTheme.typography.labelMedium)
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Sync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (sync.joined) "Two phones, one shop" else "Use this shop on a second phone",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    when {
                        !sync.configured -> "Connect once and both phones share the same records."
                        !sync.joined -> "Server saved. Sign in to finish linking this phone."
                        sync.lastSyncAt.isBlank() -> "Not synced on this phone yet."
                        else -> "Last sync ${formatDateTime(sync.lastSyncAt)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (sync.joined) {
                if (sync.pending > 0) {
                    StatusChip("${sync.pending} waiting", Tone.WARNING)
                } else {
                    StatusChip("Up to date", Tone.SUCCESS)
                }
            }
        }
        if (sync.joined) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onSync,
                enabled = !syncing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val waiting = if (sync.pending > 0) " · ${sync.pending} waiting" else ""
                Text(if (syncing) "Syncing…" else "Sync now$waiting")
            }
        }
    }
}

@Composable
private fun AccountBalancesCard(accounts: List<com.gammaerp.android.data.WalletAccount>) {
    SectionCard(title = "Money accounts") {
        if (accounts.isEmpty()) {
            Text("Add an account in Settings", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            accounts.forEach { account ->
                androidx.compose.material3.Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .55f)),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            account.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(money(account.balanceCents), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardKpis(data: DashboardData, range: SalesRange, modifier: Modifier = Modifier) {
    val totals = data.totals
    StatGrid(
        modifier = modifier,
        items = listOf(
            StatItem(
                "Revenue",
                money(totals.revenueCents),
                quantityLabel(totals.salesCount, "sale"),
                Tone.SUCCESS,
                cents = totals.revenueCents,
            ),
            StatItem(
                "Net profit",
                money(totals.netProfitCents),
                if (totals.expensesCents > 0) "− ${money(totals.expensesCents)} expenses" else null,
                if (totals.netProfitCents >= 0) Tone.SUCCESS else Tone.DANGER,
                cents = totals.netProfitCents,
            ),
            StatItem(
                "Owed to you",
                money(data.receivables.owedCents),
                quantityLabel(data.receivables.debtorCount, "customer"),
                if (data.receivables.owedCents > 0) Tone.WARNING else Tone.NEUTRAL,
                cents = data.receivables.owedCents,
            ),
            StatItem(
                "Overdue",
                money(data.receivables.overdueCents),
                null,
                if (data.receivables.overdueCents > 0) Tone.DANGER else Tone.NEUTRAL,
                cents = data.receivables.overdueCents,
            ),
        ),
    )
}

@Composable
private fun TrendCard(data: DashboardData, modifier: Modifier = Modifier) {
    SectionCard(title = "Sales trend", modifier = modifier) {
        if (data.days <= 1) {
            Column {
                Text(money(data.totals.revenueCents), style = MaterialTheme.typography.headlineSmall)
                Text(
                    quantityLabel(data.totals.salesCount, "sale") + " today",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (data.series.isEmpty()) {
            EmptyState("No sales in this period yet.")
        } else {
            val max = data.series.maxOf { it.revenueCents }.coerceAtLeast(1)
            Row(
                Modifier.fillMaxWidth().height(104.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                data.series.forEachIndexed { index, point ->
                    val fraction = (point.revenueCents.toFloat() / max).coerceIn(0.02f, 1f)
                    val animatedFraction by animateFloatAsState(fraction, animationSpec = tween(520, delayMillis = index * 18), label = "sales-bar")
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.82f),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(animatedFraction)
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                        RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                                    ),
                            )
                        }
                        val showLabel = data.days <= 7 || index % 5 == 0 || index == data.series.lastIndex
                        Text(
                            text = if (showLabel) point.day.takeLast(2) else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BestSellersCard(data: DashboardData, modifier: Modifier = Modifier) {
    SectionCard(title = "Best sellers", modifier = modifier) {
        if (data.topProducts.isEmpty()) {
            EmptyState("No sales in this period yet.")
        } else {
            data.topProducts.forEachIndexed { index, product ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            product.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${product.qty} sold",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(money(product.revenueCents), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun LowStockCard(
    data: DashboardData,
    onPurchase: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = "Low stock",
        modifier = modifier,
        action = {
            TextButton(onClick = onManage) { Text("Manage", style = MaterialTheme.typography.labelMedium) }
        },
    ) {
        if (data.lowStock.isEmpty()) {
            EmptyState("Stock levels look healthy.")
        } else {
            data.lowStock.forEach { product ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        product.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (product.stock <= 0) {
                        StatusChip("Out of stock", Tone.DANGER)
                    } else {
                        StatusChip("${product.stock} left", Tone.WARNING)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(onClick = onPurchase, modifier = Modifier.fillMaxWidth()) {
                Text("Reorder")
            }
        }
    }
}

@Composable
private fun DebtorsCard(
    data: DashboardData,
    onOpenCustomer: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val debtors = data.receivables
    SectionCard(
        title = "Who owes you",
        modifier = modifier,
        action = {
            Text(
                quantityLabel(debtors.debtorCount, "customer"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        if (debtors.debtors.isEmpty()) {
            EmptyState("Nobody owes you anything.")
        } else {
            debtors.debtors.forEach { debtor ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCustomer(debtor.id) }
                        .rowPressScale()
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            debtor.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (debtor.phone.isNotBlank()) {
                            Text(
                                debtor.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(debtor.balanceCents), style = MaterialTheme.typography.titleSmall)
                        if (debtor.overdueCents > 0) {
                            StatusChip("${money(debtor.overdueCents)} overdue", Tone.DANGER)
                        }
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private data class CreateAction(
    val label: String,
    val detail: String,
    val icon: ImageVector,
    val route: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val actions = remember {
        listOf(
            CreateAction("New sale", "Counter or courier order", Icons.Filled.PointOfSale, Routes.SELL),
            CreateAction("New purchase", "Add stock from a supplier", Icons.Filled.LocalShipping, Routes.purchases()),
            CreateAction("New expense", "Rent, transport, packaging", Icons.Filled.Payments, Routes.expenses(create = true)),
            CreateAction("New party", "Customer or supplier", Icons.Filled.PersonAdd, Routes.parties(create = true)),
            CreateAction("New product", "Add an item to the catalogue", Icons.Filled.Inventory2, Routes.products(create = true)),
        )
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 24.dp)) {
            Text(
                "Create",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            actions.forEach { action ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(action.route) }
                        .rowPressScale()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                                RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            action.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
