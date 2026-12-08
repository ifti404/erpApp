package com.gammaerp.android.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.ui.graphics.vector.ImageVector

object Routes {
    const val DASHBOARD = "dashboard"
    const val CASHFLOW = "cashflow"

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
    const val TRANSFERS = "transfers"
    const val OTHER_PAYMENTS = "other_payments"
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

enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    DASHBOARD(Routes.DASHBOARD, "Dashboard", Icons.Filled.Dashboard),
    SALES(Routes.sales(), "Sales", Icons.Filled.PointOfSale),
    PRODUCTS(Routes.products(), "Products", Icons.Filled.Inventory2),
    CASHFLOW(Routes.CASHFLOW, "Cashflow", Icons.Filled.AccountBalanceWallet);

    val baseRoute: String get() = route.substringBefore("?")
}

fun isTopDestinationSelected(currentRoute: String, destination: TopDestination): Boolean {
    val base = currentRoute.substringBefore("?")
    return when (destination) {
        else -> base == destination.baseRoute
    }
}
