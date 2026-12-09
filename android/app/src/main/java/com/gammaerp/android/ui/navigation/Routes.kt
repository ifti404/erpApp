package com.gammaerp.android.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

object Routes {
    const val DASHBOARD = "dashboard"
    const val LEDGER = "ledger"

    const val SALES_PATTERN = "sales?status={status}&q={q}"
    const val SELL = "sell"
    const val PURCHASES_PATTERN = "purchases?draft={draft}"
    const val PRODUCTS_PATTERN = "products?create={create}"
    const val PARTIES_PATTERN = "parties?create={create}"
    const val EXPENSES_PATTERN = "expenses?create={create}"
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val SYNC = "sync"
    const val PROFILE = "profile"
    const val ACTIVITY = "activity"
    const val SEARCH = "search"
    const val COURIER = "courier"
    const val CUSTOMER_DETAIL = "parties/customer/{id}"
    const val SUPPLIER_DETAIL = "parties/supplier/{id}"

    fun sales(status: String = "ALL", query: String = ""): String =
        "sales?status=$status&q=${android.net.Uri.encode(query)}"
    fun purchases(lowStockDraft: Boolean = false): String = "purchases?draft=${if (lowStockDraft) "low" else "none"}"
    fun products(create: Boolean = false): String = "products?create=$create"
    fun parties(create: Boolean = false): String = "parties?create=$create"
    fun expenses(create: Boolean = false): String = "expenses?create=$create"
    fun customer(id: Int): String = "parties/customer/$id"
    fun supplier(id: Int): String = "parties/supplier/$id"
}

/**
 * Every place the app can go from the bar. The owner picks which of these sit
 * in the bottom bar; the rest go into the More sheet, in this same order.
 */
data class AppDestination(
    /** Saved in settings; never change an existing key. */
    val key: String,
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    val baseRoute: String get() = route.substringBefore("?")
}

val appDestinations: List<AppDestination> = listOf(
    AppDestination("dashboard", Routes.DASHBOARD, "Dashboard", Icons.Filled.Dashboard),
    AppDestination("sales", Routes.sales(), "Sales", Icons.Filled.PointOfSale),
    AppDestination("products", Routes.products(), "Products", Icons.Filled.Inventory2),
    AppDestination("ledger", Routes.LEDGER, "Ledger", Icons.Filled.AccountBalanceWallet),
    AppDestination("purchases", Routes.purchases(), "Purchases", Icons.Filled.LocalShipping),
    AppDestination("expenses", Routes.expenses(), "Expenses", Icons.Filled.ReceiptLong),
    AppDestination("parties", Routes.parties(), "Customers & suppliers", Icons.Filled.People),
    AppDestination("courier", Routes.COURIER, "Courier payouts", Icons.Filled.LocalShipping),
    AppDestination("activity", Routes.ACTIVITY, "Activity log", Icons.Filled.History),
    AppDestination("settings", Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

val defaultBottomBarKeys: List<String> = listOf("dashboard", "sales", "products", "ledger")

/** The bar as picked by the owner, always in the catalog's order. */
fun bottomBarDestinations(keys: List<String>): List<AppDestination> {
    val chosen = if (keys.isEmpty()) defaultBottomBarKeys else keys
    val wanted = chosen.toSet()
    return appDestinations.filter { it.key in wanted }
}

fun moreDestinations(keys: List<String>): List<AppDestination> {
    val inBar = bottomBarDestinations(keys).map { it.key }.toSet()
    return appDestinations.filterNot { it.key in inBar }
}

fun isDestinationSelected(currentRoute: String, destination: AppDestination): Boolean =
    currentRoute.substringBefore("?") == destination.baseRoute
