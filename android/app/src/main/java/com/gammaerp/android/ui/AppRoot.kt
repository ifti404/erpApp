package com.gammaerp.android.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gammaerp.android.ui.activity.ActivityScreen
import com.gammaerp.android.ui.auth.ShopSetupWizard
import com.gammaerp.android.ui.auth.SplashScreen
import com.gammaerp.android.ui.backup.BackupScreen
import com.gammaerp.android.ui.cashflow.LedgerScreen
import com.gammaerp.android.ui.components.hapticOnEveryTap
import com.gammaerp.android.ui.components.rowPressScale
import com.gammaerp.android.ui.courier.CourierScreen
import com.gammaerp.android.ui.dashboard.DashboardScreen
import com.gammaerp.android.ui.expenses.ExpensesScreen
import com.gammaerp.android.ui.navigation.AppDestination
import com.gammaerp.android.ui.navigation.Routes
import com.gammaerp.android.ui.navigation.appDestinations
import com.gammaerp.android.ui.navigation.bottomBarDestinations
import com.gammaerp.android.ui.navigation.isDestinationSelected
import com.gammaerp.android.ui.navigation.moreDestinations
import com.gammaerp.android.ui.parties.CustomerDetailScreen
import com.gammaerp.android.ui.parties.PartiesScreen
import com.gammaerp.android.ui.parties.SupplierDetailScreen
import com.gammaerp.android.ui.products.ProductsScreen
import com.gammaerp.android.ui.profile.ProfileScreen
import com.gammaerp.android.ui.purchases.PurchasesScreen
import com.gammaerp.android.ui.sales.SalesScreen
import com.gammaerp.android.ui.search.SearchScreen
import com.gammaerp.android.ui.sell.SellScreen
import com.gammaerp.android.ui.settings.SettingsScreen
import com.gammaerp.android.ui.sync.SyncScreen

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
        bottomBarKeys = state.bottomBarKeys,
        onDismissHint = viewModel::dismissNavigationHint,
        onSyncNow = viewModel::syncNow,
        onClearSyncMessage = viewModel::clearSyncMessage,
        onOpenSync = { nav.navigate(Routes.SYNC) },
        onThemeMode = viewModel::setThemeMode,
        onColorPalette = viewModel::setColorPalette,
        onVibrationEnabled = viewModel::setVibrationEnabled,
        onBottomBarChange = viewModel::setBottomBar,
        onOpenBackup = { nav.navigate(Routes.BACKUP) },
        onOpenProfile = { nav.navigate(Routes.PROFILE) },
        onOpenSearch = { nav.navigate(Routes.SEARCH) },
        onOpenCustomer = { id -> nav.navigate(Routes.customer(id)) },
        onOpenSupplier = { id -> nav.navigate(Routes.supplier(id)) },
        onOpenProducts = { nav.navigate(Routes.products()) },
        onOpenSalesSearch = { label -> nav.navigate(Routes.sales(query = label)) },
        onOpenPurchases = { nav.navigate(Routes.purchases()) },
        onOpenExpenses = { nav.navigate(Routes.expenses()) },
        onOpenLedger = { nav.selectTab(Routes.LEDGER) },
        profilePhoto = state.profilePhoto,
        dataWarning = state.dataWarning,
    )

    CompositionLocalProvider(LocalAppChrome provides chrome) {
        BoxWithConstraints(Modifier.fillMaxSize().hapticOnEveryTap(context, state.vibrationEnabled)) {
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
                    bottomBar = { AppBottomBar(nav, state.bottomBarKeys) },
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

/** Narrowest a bottom-bar item may get before the bar starts to scroll. */
private val BarItemMinWidth = 72.dp

/**
 * The phone bottom bar. It is built from fixed-width items, not Material's
 * NavigationBarItem: that item keeps its width with a Row weight, and Compose
 * ignores weights inside a scrollable row, which squashed the bar on phones.
 */
@Composable
internal fun AppBottomBar(nav: NavHostController, keys: List<String>) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    var moreOpen by remember { mutableStateOf(false) }
    val bar = bottomBarDestinations(keys)
    val more = moreDestinations(keys)
    Surface(color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints {
            // An item takes an equal share of the width, but never less than a
            // thumb-sized 72 dp: past that the bar scrolls instead of shrinking.
            val count = bar.size + if (more.isEmpty()) 0 else 1
            val itemWidth = maxOf(BarItemMinWidth, maxWidth / count.coerceAtLeast(1))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                bar.forEach { destination ->
                    BarItem(
                        label = destination.label,
                        icon = destination.icon,
                        selected = isDestinationSelected(route, destination),
                        tag = "bar:${destination.key}",
                        modifier = Modifier.width(itemWidth),
                        onClick = { nav.selectTab(destination.route) },
                    )
                }
                if (more.isNotEmpty()) {
                    BarItem(
                        label = "More",
                        icon = Icons.Filled.MoreHoriz,
                        selected = more.any { isDestinationSelected(route, it) },
                        tag = "bar:more",
                        modifier = Modifier.width(itemWidth),
                        onClick = { moreOpen = true },
                    )
                }
            }
        }
    }
    if (moreOpen) {
        MoreSheet(
            destinations = more,
            onDismiss = { moreOpen = false },
            onPick = { target ->
                moreOpen = false
                nav.navigate(target.route)
            },
        )
    }
}

@Composable
private fun BarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val content = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier
            .testTag(tag)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content)
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(
    destinations: List<AppDestination>,
    onDismiss: () -> Unit,
    onPick: (AppDestination) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "More",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            destinations.forEach { destination ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(destination) }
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
                    Text(destination.label, style = MaterialTheme.typography.bodyLarge)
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
            appDestinations.forEach { destination ->
                NavigationRailItem(
                    selected = isDestinationSelected(route, destination),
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
 * no longer needs a tap for every jump. Only top-level tabs respond: a form or
 * a detail screen keeps its own gestures.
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
    val bar = bottomBarDestinations(LocalAppChrome.current.bottomBarKeys)
    val tabIndex = bar.indexOfFirst { isDestinationSelected(currentRoute, it) }
    val onSwipe: (Int) -> Unit = { step ->
        val next = tabIndex + step
        if (next in bar.indices) {
            nav.selectTab(bar[next].route)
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

        composable(Routes.LEDGER) { LedgerScreen() }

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

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenBackup = { nav.navigate(Routes.BACKUP) },
                onOpenSync = { nav.navigate(Routes.SYNC) },
                onOpenProfile = { nav.navigate(Routes.PROFILE) },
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
