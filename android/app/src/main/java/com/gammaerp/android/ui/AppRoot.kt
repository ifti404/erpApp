package com.gammaerp.android.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.gammaerp.android.ui.components.hapticTap
import com.gammaerp.android.ui.components.rowPressScale
import com.gammaerp.android.ui.auth.ShopSetupWizard
import com.gammaerp.android.ui.auth.SplashScreen
import com.gammaerp.android.ui.backup.BackupScreen
import com.gammaerp.android.ui.courier.CourierScreen
import com.gammaerp.android.ui.dashboard.DashboardScreen
import com.gammaerp.android.ui.cashflow.CashflowScreen
import com.gammaerp.android.ui.expenses.ExpensesScreen
import com.gammaerp.android.ui.otherpayments.OtherPaymentsScreen
import com.gammaerp.android.ui.navigation.Routes
import com.gammaerp.android.ui.navigation.TopDestination
import com.gammaerp.android.ui.navigation.isTopDestinationSelected
import com.gammaerp.android.ui.parties.CustomerDetailScreen
import com.gammaerp.android.ui.activity.ActivityScreen
import com.gammaerp.android.ui.search.SearchScreen
import com.gammaerp.android.ui.parties.PartiesScreen
import com.gammaerp.android.ui.profile.ProfileScreen
import com.gammaerp.android.ui.parties.SupplierDetailScreen
import com.gammaerp.android.ui.products.ProductsScreen
import com.gammaerp.android.ui.purchases.PurchasesScreen
import com.gammaerp.android.ui.sales.SalesScreen
import com.gammaerp.android.ui.sell.SellScreen
import com.gammaerp.android.ui.settings.SettingsScreen
import com.gammaerp.android.ui.sync.SyncScreen
import com.gammaerp.android.ui.transfers.TransfersScreen

@Composable
fun AppRoot(state: AppUiState, viewModel: AppViewModel) {
    when {
        state.loading -> SplashScreen()
        state.setupNeeded -> ShopSetupWizard(
            busy = state.busy,
            error = state.error,
            onFinish = viewModel::completeSetup,
        )
        else -> SignedInApp(state = state, viewModel = viewModel)
    }
}

@Composable
private fun SignedInApp(state: AppUiState, viewModel: AppViewModel) {
    val nav = rememberNavController()
    val context = LocalContext.current
    // Coming back to the app quietly catches up with the other phone.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.maybeAutoSync() }
    val chrome = AppChrome(
        userName = state.ownerName,
        shopName = state.shopName,
        themeMode = state.themeMode,
        colorPalette = state.colorPalette,
        vibrationEnabled = state.vibrationEnabled,
        syncJoined = state.syncJoined,
        syncPending = state.syncPending,
        syncBusy = state.syncBusy,
        syncMessage = state.syncMessage,
        dataRevision = state.dataRevision,
        lastBackupAt = state.lastBackupAt,
        hintSeen = state.hintSeen,
        onDismissHint = viewModel::dismissNavigationHint,
        onSyncNow = viewModel::syncNow,
        onClearSyncMessage = viewModel::clearSyncMessage,
        onOpenSync = {
            hapticTap(context, state.vibrationEnabled)
            nav.navigate(Routes.SYNC)
        },
        onThemeMode = viewModel::setThemeMode,
        onColorPalette = viewModel::setColorPalette,
        onVibrationEnabled = viewModel::setVibrationEnabled,
        onOpenSettings = { nav.navigate(Routes.SETTINGS) },
        onOpenBackup = { nav.navigate(Routes.BACKUP) },
        onOpenExpenses = { nav.navigate(Routes.expenses()) },
        onOpenTransfers = { nav.navigate(Routes.TRANSFERS) },
        onOpenProfile = { nav.navigate(Routes.PROFILE) },
        onOpenSearch = { nav.navigate(Routes.SEARCH) },
        onOpenActivity = { nav.navigate(Routes.ACTIVITY) },
        onOpenCustomer = { id -> nav.navigate(Routes.customer(id)) },
        onOpenSupplier = { id -> nav.navigate(Routes.supplier(id)) },
        onOpenProducts = { nav.navigate(Routes.products()) },
        onOpenSalesSearch = { label -> nav.navigate(Routes.sales(query = label)) },
        profilePhoto = state.profilePhoto,
        dataWarning = state.dataWarning,
    )

    CompositionLocalProvider(LocalAppChrome provides chrome) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    AppRail(nav)
                    Box(Modifier.weight(1f)) {
                        AppNavHost(nav)
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = { AppBottomBar(nav) },
                ) { padding ->
                    AppNavHost(
                        nav = nav,
                        modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                    )
                }
            }
        }
    }
}

internal data class ExtraDestination(
    val route: String,
    val label: String,
    val detail: String,
    val icon: ImageVector,
)

internal val extraDestinations = listOf(
    ExtraDestination(Routes.purchases(), "Purchases", "Stock and suppliers", Icons.Filled.LocalShipping),
    ExtraDestination(Routes.expenses(), "Expenses", "Rent, transport, packaging", Icons.Filled.ReceiptLong),
    ExtraDestination(Routes.COURIER, "Courier payouts", "Settle cash with couriers", Icons.Filled.LocalShipping),
    ExtraDestination(Routes.TRANSFERS, "Transfers", "Move money between accounts", Icons.Filled.AccountBalanceWallet),
    ExtraDestination(Routes.parties(), "Customers & suppliers", "Manage customers and suppliers", Icons.Filled.People),
    ExtraDestination(Routes.OTHER_PAYMENTS, "Other payments", "Money in/out outside customers", Icons.Filled.ReceiptLong),
    ExtraDestination(Routes.SETTINGS, "Settings", "Shop, wallets, delivery methods", Icons.Filled.Settings),
    ExtraDestination(Routes.ACTIVITY, "Activity log", "What changed, and when", Icons.Filled.History),
)

@Composable
private fun AppBottomBar(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    var moreOpen by remember { mutableStateOf(false) }
    val onExtra = extraDestinations.any { route.substringBefore("?") == it.route.substringBefore("?") }
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        TopDestination.entries.forEach { destination ->
            NavigationBarItem(
                selected = isTopDestinationSelected(route, destination),
                onClick = { nav.selectTab(destination.route) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(
                        destination.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = false,
            )
        }
        NavigationBarItem(
            selected = onExtra,
            onClick = { moreOpen = true },
            icon = { Icon(Icons.Filled.MoreHoriz, contentDescription = null) },
            label = { Text("More", maxLines = 1) },
            alwaysShowLabel = false,
        )
    }
    if (moreOpen) {
        MoreSheet(
            onDismiss = { moreOpen = false },
            onPick = { target ->
                moreOpen = false
                nav.navigate(target)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "More",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            extraDestinations.forEach { destination ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(destination.route) }
                        .rowPressScale()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            destination.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(destination.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRail(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        // Twelve destinations cannot fit a landscape phone, so the rail scrolls.
        Column(Modifier.verticalScroll(rememberScrollState())) {
        TopDestination.entries.forEach { destination ->
            NavigationRailItem(
                selected = isTopDestinationSelected(route, destination),
                onClick = { nav.selectTab(destination.route) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(
                        destination.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
            )
        }
        extraDestinations.forEach { destination ->
            NavigationRailItem(
                selected = route.substringBefore("?") == destination.route.substringBefore("?"),
                onClick = { nav.navigate(destination.route) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(
                        destination.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
            )
        }
        }
    }
}

private fun NavHostController.selectTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = false }
    }
}

/**
 * A horizontal flick moves to the next or previous bottom-bar tab, so the bar
 * no longer needs a tap for every jump. Only the four top-level tabs respond:
 * a form or a detail screen keeps its own gestures.
 */
private fun Modifier.swipeTabs(tabIndex: Int, onSwipe: (Int) -> Unit): Modifier {
    if (tabIndex < 0) return this
    return this.pointerInput(tabIndex) {
        val threshold = 64.dp.toPx()
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { total = 0f },
            onDragEnd = {
                val distance = total
                total = 0f
                when {
                    distance <= -threshold -> onSwipe(1)
                    distance >= threshold -> onSwipe(-1)
                }
            },
        ) { _, dragAmount -> total += dragAmount }
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, modifier: Modifier = Modifier) {
    val open: (String) -> Unit = { route -> nav.navigate(route) }
    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route.orEmpty()
    val tabIndex = TopDestination.entries.indexOfFirst { isTopDestinationSelected(currentRoute, it) }
    val onSwipe: (Int) -> Unit = { step ->
        val next = tabIndex + step
        if (next in TopDestination.entries.indices) {
            nav.selectTab(TopDestination.entries[next].route)
        }
    }

    NavHost(
        navController = nav,
        startDestination = Routes.DASHBOARD,
        modifier = modifier.swipeTabs(tabIndex, onSwipe),
        enterTransition = {
            slideInHorizontally(animationSpec = tween(260), initialOffsetX = { it / 14 }) + fadeIn(tween(220))
        },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(200)) },
        popExitTransition = {
            slideOutHorizontally(animationSpec = tween(220), targetOffsetX = { it / 14 }) + fadeOut(tween(160))
        },
    ) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(onNavigate = open)
        }

        composable(Routes.CASHFLOW) { CashflowScreen() }

        composable(
            route = Routes.SALES_PATTERN,
            arguments = listOf(
                navArgument("status") {
                    type = NavType.StringType
                    defaultValue = "ALL"
                },
                navArgument("q") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { entry ->
            SalesScreen(
                onNavigate = open,
                statusArg = entry.arguments?.getString("status") ?: "ALL",
                queryArg = entry.arguments?.getString("q").orEmpty(),
            )
        }

        composable(Routes.SELL) {
            SellScreen(onBack = { nav.popBackStack() })
        }

        composable(
            route = Routes.PURCHASES_PATTERN,
            arguments = listOf(
                navArgument("draft") {
                    type = NavType.StringType
                    defaultValue = "none"
                },
            ),
        ) {
            PurchasesScreen()
        }

        composable(
            route = Routes.PRODUCTS_PATTERN,
            arguments = listOf(
                navArgument("create") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            ProductsScreen()
        }

        composable(
            route = Routes.PARTIES_PATTERN,
            arguments = listOf(
                navArgument("create") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            PartiesScreen(onNavigate = open)
        }

        composable(
            route = Routes.EXPENSES_PATTERN,
            arguments = listOf(
                navArgument("create") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            ExpensesScreen(onBack = { nav.popBackStack() })
        }

        composable(
            route = Routes.CUSTOMER_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.IntType }),
        ) {
            CustomerDetailScreen(onBack = { nav.popBackStack() })
        }

        composable(
            route = Routes.SUPPLIER_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.IntType }),
        ) {
            SupplierDetailScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.COURIER) {
            CourierScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.TRANSFERS) {
            TransfersScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.OTHER_PAYMENTS) {
            OtherPaymentsScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenBackup = { nav.navigate(Routes.BACKUP) },
                onOpenSync = { nav.navigate(Routes.SYNC) },
            )
        }

        composable(Routes.SYNC) {
            SyncScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.BACKUP) {
            BackupScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.SEARCH) {
            SearchScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.PROFILE) {
            ProfileScreen(onBack = { nav.popBackStack() })
        }

        composable(Routes.ACTIVITY) {
            ActivityScreen(onBack = { nav.popBackStack() })
        }
    }
}
