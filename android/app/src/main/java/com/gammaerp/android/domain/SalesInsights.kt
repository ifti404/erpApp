package com.gammaerp.android.domain

import com.gammaerp.android.data.Sale
import com.gammaerp.android.data.DeliveryStatus
import com.gammaerp.android.data.SalesRange

enum class KpiKey { TOTAL, IN_TRANSIT, ON_HOLD, REVERSED }

enum class SaleStatusFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PENDING("Pending"),
    PAID("Paid"),
    IN_TRANSIT("In transit"),
    DELIVERED("Delivered"),
    ON_HOLD("Hold"),
    RETURNED("Returned"),
    CANCELLED("Cancelled"),
    REVERSED("Returns / cancelled"),
}

data class SaleFilters(
    val status: SaleStatusFilter = SaleStatusFilter.ALL,
    val delivery: String = "",
    val range: SalesRange = SalesRange.ALL,
    val customer: String = "",
    val account: String = "",
    val channel: String = "",
) {
    val activeCount: Int
        get() = listOf(
            status != SaleStatusFilter.ALL,
            delivery.isNotBlank(),
            range != SalesRange.ALL,
            customer.isNotBlank(),
            account.isNotBlank(),
            channel.isNotBlank(),
        ).count { it }

    fun cleared(): SaleFilters = SaleFilters()
}

data class SalesKpi(
    val key: KpiKey,
    val label: String,
    val count: Int,
    val amountCents: Long,
)

private fun matchesStatus(sale: Sale, status: SaleStatusFilter): Boolean = when (status) {
    SaleStatusFilter.ALL -> true
    SaleStatusFilter.ACTIVE -> !sale.isReversed
    SaleStatusFilter.PENDING -> !sale.isReversed && sale.deliveryStatus == DeliveryStatus.PENDING
    SaleStatusFilter.PAID -> !sale.isReversed && sale.deliveryStatus == DeliveryStatus.PAID
    SaleStatusFilter.IN_TRANSIT -> sale.isInTransit
    SaleStatusFilter.DELIVERED -> !sale.isReversed && sale.deliveryStatus == DeliveryStatus.DELIVERED
    SaleStatusFilter.ON_HOLD -> sale.isOnHold
    SaleStatusFilter.RETURNED -> sale.deliveryStatus == DeliveryStatus.RETURNED
    SaleStatusFilter.CANCELLED -> sale.deliveryStatus == DeliveryStatus.CANCELLED
    SaleStatusFilter.REVERSED -> sale.isReversed
}

/**
 * Refines the orders the server already filtered. Date range and delivery are
 * applied server-side (the API owns Dhaka-day boundaries), so this only narrows
 * by the filters the API does not understand: status, payment state, customer.
 */
fun filterSales(sales: List<Sale>, filters: SaleFilters): List<Sale> {
    val customer = filters.customer.trim()
    return sales.filter { sale ->
        matchesStatus(sale, filters.status) &&
            (filters.account.isBlank() || sale.accountName.equals(filters.account, ignoreCase = true)) &&
            (filters.channel.isBlank() || sale.channelName.equals(filters.channel, ignoreCase = true)) &&
            (customer.isBlank() ||
                sale.displayName.contains(customer, ignoreCase = true) ||
                sale.customerPhone.contains(customer, ignoreCase = true))
    }
}

fun salesKpis(sales: List<Sale>): List<SalesKpi> {
    val active = sales.filter { !it.isReversed }
    val inTransit = sales.filter { it.isInTransit }
    val onHold = sales.filter { it.isOnHold }
    val reversed = sales.filter { it.isReversed }
    return listOf(
        SalesKpi(KpiKey.TOTAL, "Total orders", active.size, active.sumOf { it.totalCents }),
        SalesKpi(KpiKey.IN_TRANSIT, "In transit", inTransit.size, inTransit.sumOf { it.totalCents }),
        // On hold means money still owed, so the amount is the unpaid balance.
        SalesKpi(KpiKey.ON_HOLD, "On hold", onHold.size, onHold.sumOf { it.totalCents }),
        SalesKpi(KpiKey.REVERSED, "Returns / cancelled", reversed.size, reversed.sumOf { it.totalCents }),
    )
}

/** The list filter that corresponds to tapping a KPI card. */
fun statusForKpi(key: KpiKey): SaleStatusFilter = when (key) {
    KpiKey.TOTAL -> SaleStatusFilter.ACTIVE
    KpiKey.IN_TRANSIT -> SaleStatusFilter.IN_TRANSIT
    KpiKey.ON_HOLD -> SaleStatusFilter.ON_HOLD
    KpiKey.REVERSED -> SaleStatusFilter.REVERSED
}
