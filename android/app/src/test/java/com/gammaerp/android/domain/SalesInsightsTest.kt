package com.gammaerp.android.domain

import com.gammaerp.android.data.Sale
import com.gammaerp.android.data.DeliveryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SalesInsightsTest {

    private fun sale(
        id: String,
        total: Long,
        due: Long = 0,
        cod: Long = 0,
        delivery: String = "",
        reversed: Boolean = false,
        payoutId: String? = null,
        customer: String = "Rahim",
        phone: String = "01711111111",
        status: DeliveryStatus = DeliveryStatus.PENDING,
    ) = Sale(
        id = id,
        orderLabel = "ORD-$id",
        totalCents = total,
        dueCents = due,
        codCents = cod,
        deliveryMethod = delivery,
        reversedAt = if (reversed) "2026-01-01T00:00:00Z" else null,
        reversalKind = if (reversed) "void" else "",
        payoutId = payoutId,
        customerName = customer,
        customerPhone = phone,
        deliveryStatus = status,
    )

    @Test
    fun `total orders ignores reversed orders`() {
        val orders = listOf(
            sale("1", 100_000),
            sale("2", 50_000, reversed = true),
        )
        val total = salesKpis(orders).first { it.key == KpiKey.TOTAL }
        assertEquals(1, total.count)
        assertEquals(100_000L, total.amountCents)
    }

    @Test
    fun `in transit counts only unsettled courier deliveries`() {
        val orders = listOf(
            sale("1", 10_000, cod = 10_000, delivery = "Steadfast", status = DeliveryStatus.IN_TRANSIT),
            sale("2", 20_000, cod = 20_000, delivery = "Pathao", payoutId = "payout-1"),
            sale("3", 30_000, delivery = "Self Pickup"),
            sale("4", 40_000, cod = 40_000, delivery = "Ifti", reversed = true),
            sale("5", 50_000, delivery = ""),
        )
        val inTransit = salesKpis(orders).first { it.key == KpiKey.IN_TRANSIT }
        assertEquals(1, inTransit.count)
        assertEquals(10_000L, inTransit.amountCents)
    }

    @Test
    fun `on hold counts manually held orders`() {
        val orders = listOf(
            sale("1", 30_000, due = 12_000, status = DeliveryStatus.HOLD),
            sale("2", 20_000, due = 0),
            sale("3", 40_000, due = 5_000, reversed = true),
        )
        val onHold = salesKpis(orders).first { it.key == KpiKey.ON_HOLD }
        assertEquals(1, onHold.count)
        assertEquals(30_000L, onHold.amountCents)
    }

    @Test
    fun `returns and cancelled report reversed totals`() {
        val orders = listOf(
            sale("1", 30_000),
            sale("2", 4_000, reversed = true),
            sale("3", 6_000, reversed = true),
        )
        val reversed = salesKpis(orders).first { it.key == KpiKey.REVERSED }
        assertEquals(2, reversed.count)
        assertEquals(10_000L, reversed.amountCents)
    }

    @Test
    fun `kpi click maps to a list filter`() {
        assertEquals(SaleStatusFilter.ACTIVE, statusForKpi(KpiKey.TOTAL))
        assertEquals(SaleStatusFilter.IN_TRANSIT, statusForKpi(KpiKey.IN_TRANSIT))
        assertEquals(SaleStatusFilter.ON_HOLD, statusForKpi(KpiKey.ON_HOLD))
        assertEquals(SaleStatusFilter.REVERSED, statusForKpi(KpiKey.REVERSED))
    }

    @Test
    fun `filters combine status and customer`() {
        val orders = listOf(
            sale("1", 10_000, due = 10_000, customer = "Rahim Uddin"),
            sale("2", 20_000, cod = 20_000, delivery = "Steadfast", customer = "Karim"),
            sale("3", 30_000, customer = "Rahim Uddin"),
        )
        val rahim = filterSales(orders, SaleFilters(customer = "rahim"))
        assertEquals(listOf("1", "3"), rahim.map { it.id })

        val karim = filterSales(orders, SaleFilters(status = SaleStatusFilter.ACTIVE, customer = "Karim"))
        assertEquals(listOf("2"), karim.map { it.id })
    }

    @Test
    fun `reversed orders only appear under the reversed filter`() {
        val orders = listOf(
            sale("1", 10_000),
            sale("2", 20_000, reversed = true),
        )
        assertEquals(listOf("1"), filterSales(orders, SaleFilters(status = SaleStatusFilter.ACTIVE)).map { it.id })
        assertEquals(listOf("2"), filterSales(orders, SaleFilters(status = SaleStatusFilter.REVERSED)).map { it.id })
        assertEquals(2, filterSales(orders, SaleFilters(status = SaleStatusFilter.ALL)).size)
    }

    @Test
    fun `active filter count tracks each set filter`() {
        assertFalse(SaleFilters().activeCount > 0)
        val filters = SaleFilters(
            status = SaleStatusFilter.ON_HOLD,
            delivery = "Pathao",
            customer = "Karim",
        )
        assertEquals(3, filters.activeCount)
        assertEquals(0, filters.cleared().activeCount)
    }

}
