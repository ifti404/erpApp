package com.gammaerp.android.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.data.local.ShopDatabase
import com.gammaerp.android.data.local.StoreException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LocalStoreTest {

    private lateinit var context: Context
    private lateinit var db: ShopDatabase
    private lateinit var store: LocalStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(ShopDatabase.NAME)
        db = ShopDatabase(context)
        db.writableDatabase
        store = LocalStore(db)
        runBlocking { store.createShop("Test Shop", "Ayesha") }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
    }

    private suspend fun product(
        name: String = "Rice 5kg",
        price: Long = 5_000,
        cost: Long = 3_000,
        stock: Int = 10,
    ): Product = store.createProduct(
        ProductInput(
            name = name,
            sku = name.take(3).uppercase(),
            priceCents = price,
            costCents = cost,
            openingStock = stock,
        ),
    )

    @Test
    fun restoreReplacesDataOnAUsedShop() = runBlocking {
        val rice = product(stock = 10)
        store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
        )
        val snapshot = store.backup().raw
        store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
        )
        assertEquals(2, store.sales(limit = 50).sales.size)

        val restored = store.restoreBackup(snapshot)

        assertTrue("a backup with rows should restore", restored > 0)
        assertEquals(1, store.sales(limit = 50).sales.size)
        assertEquals(9, store.products().first().stock)
    }

    @Test
    fun statusAndPaymentFiltersRunInTheQuery() = runBlocking {
        val rice = product(stock = 10)
        // Paid in full, so it only matches the delivery filter.
        val transitOrder = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 5_000,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
        )
        val partPaid = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 2_000,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim"),
        )
        store.setSaleDeliveryStatus(transitOrder.id, DeliveryStatus.IN_TRANSIT)

        val inTransit = store.sales(status = com.gammaerp.android.domain.SaleStatusFilter.IN_TRANSIT, limit = 50)
        assertEquals(listOf(transitOrder.id), inTransit.sales.map { it.id })

        // Unpaid orders start as Pending; fully paid ones start as Paid.
        val pending = store.sales(status = com.gammaerp.android.domain.SaleStatusFilter.PENDING, limit = 50)
        assertEquals(listOf(partPaid.id), pending.sales.map { it.id })
    }

    @Test
    fun editingOrderRewritesSubtotalAndTotal() = runBlocking {
        val rice = product(stock = 10)
        val oil = product(name = "Oil 1L", price = 2_000, cost = 1_200, stock = 10)
        store.createSale(
            items = listOf(rice.id to 2),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
        )
        val created = store.sales().sales.single()
        assertEquals(10_000, created.subtotalCents)

        store.updateSale(
            id = created.id,
            lines = listOf(SaleEditLine(rice.id, 1), SaleEditLine(oil.id, 3)),
            customerName = created.customerName.orEmpty(),
            phone = "",
            address = "",
            deliveryMethod = "Steadfast",
            discountCents = 500,
            deliveryChargeCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            createdAt = created.createdAt,
        )
        val updated = store.sales().sales.single()
        assertEquals(11_000, updated.subtotalCents)
        assertEquals(10_500, updated.totalCents)
    }

    @Test
    fun productKeepsOpeningStockAndMovement() = runBlocking {
        val saved = product(stock = 7)
        assertEquals(7, saved.stock)
        val movements = store.movements(saved.id)
        assertEquals(1, movements.size)
        assertEquals("opening", movements.first().reason)
        assertEquals(7, movements.first().qtyDelta)
    }

    @Test
    fun variantStockFollowsSaleAndReturnedParcel() = runBlocking {
        val product = store.createProduct(ProductInput(
            name = "Shirt", priceCents = 2_000, costCents = 1_000,
            variants = listOf(ProductVariantInput("Blue / M", "SH-BM", 4, "Color: Blue, Size: M")),
        ))
        val variant = store.products().first().variants.single()
        assertEquals(4, product.stock)
        val sale = store.createSale(
            items = listOf(product.id to 2), variantIds = listOf(variant.id), deliveryMethod = "Pathao",
            discountCents = 0, advanceCents = 0, codCents = 4_500, deliveryChargeCents = 500,
            note = "", customerId = null, newCustomer = NewParty(name = "Mina"),
        )
        assertEquals(2, store.products().first().stock)
        assertEquals(2, store.products().first().variants.single().stock)
        store.reverseSale(sale.id, "returned", "returned parcel")
        val returned = store.products().first()
        assertEquals(4, returned.stock)
        assertEquals(4, returned.variants.single().stock)
        assertEquals("Courier return estimate", store.expenses().expenses.first().category)
    }

    @Test
    fun editingOrderChangesItemsAndProtectsSettledOrders() = runBlocking {
        val rice = product(stock = 8)
        val sale = store.createSale(
            items = listOf(rice.id to 2), deliveryMethod = "Steadfast", discountCents = 0,
            advanceCents = 0, codCents = 10_000, note = "", customerId = null, newCustomer = NewParty(name = "A"),
        )
        store.updateSale(sale.id, listOf(SaleEditLine(rice.id, 3)), "A", "017", "", "Steadfast", 0, 0, 0, 15_000, "edited", sale.createdAt)
        val edited = store.sales().sales.first()
        assertEquals(15_000L, edited.totalCents)
        assertEquals(5, store.products().first().stock)
        assertEquals(3, edited.items.single().qty)
        val payout = store.createPayout("Steadfast", listOf(sale.id), 15_000, 0, "")
        assertTrue(payout.id.startsWith("PAY-"))
        try {
            store.updateSale(sale.id, listOf(SaleEditLine(rice.id, 1)), "A", "", "", "Steadfast", 0, 0, 0, 5_000, "", sale.createdAt)
            fail("expected a settled order edit to be blocked")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("paid out"))
        }
    }

    @Test
    fun cashflowKeepsMoneyReceivedWhenOrderIsReturned() = runBlocking {
        val account = store.createAccount("Cash", 0)
        val item = product(stock = 5)
        val sale = store.createSale(
            items = listOf(item.id to 1), deliveryMethod = "Pathao", discountCents = 0,
            advanceCents = 2_500, codCents = 2_500, deliveryChargeCents = 500,
            note = "", customerId = null, newCustomer = null,
            flow = MoneyFlow(account.id, account.name),
        )
        store.reverseSale(sale.id, "returned", "parcel came back")
        assertEquals(2_500L, store.wallets().account(account.id)!!.balanceCents)
        val cash = store.cashflow()
        assertEquals(1, cash.count { it.id == sale.id })
        assertEquals(2_500L, cash.first { it.id == sale.id }.amountCents)
        assertTrue(cash.none { it.kind == "Expense" && it.description.contains("return estimate", true) })
    }

    @Test
    fun payoutFeeIsTakenAfterDeliveryIsDeducted() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 2), deliveryMethod = "Steadfast", discountCents = 0,
            advanceCents = 0, codCents = 10_000, deliveryChargeCents = 1_000,
            note = "", customerId = null, newCustomer = null,
        )
        val payout = store.createPayout(
            method = "Steadfast",
            orderIds = listOf(sale.id),
            amountCents = 8_910,
            chargeCents = 0,
            note = "",
            serviceFeeMode = "PERCENT",
            serviceFeeRateBps = 100,
        )
        // 10,000 COD - 1,000 delivery = 9,000 base; 1% fee = 90; expected 8,910.
        assertEquals(90L, payout.serviceFeeCents)
        assertEquals(8_910L, payout.expectedCents)
    }

    @Test
    fun dayCloseSavesCountedCashDifference() = runBlocking {
        val account = store.createAccount("Cash", 0)
        val close = store.saveDayClose("2026-11-29", account.name, 2_000, 1_800, "short by 200")
        assertEquals(-200L, close.differenceCents)
        assertEquals(1, store.dayCloses().size)
    }

    @Test
    fun saleComputesTotalsStockAndOrderNumber() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 2),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 2_000,
            codCents = 3_000,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim", phone = "01711111111"),
        )

        assertEquals("ORD-01", sale.orderLabel)
        assertEquals(10_000L, sale.subtotalCents)
        assertEquals(10_000L, sale.totalCents)
        assertEquals(2_000L, sale.advanceCents)
        assertEquals(3_000L, sale.codCents)
        assertEquals(5_000L, sale.dueCents)
        assertEquals(6_000L, sale.costCents)
        assertEquals("credit", sale.paymentMethod)
        assertNotNull(sale.customerId)

        assertEquals(8, store.products().first().stock)

        val second = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 5_000,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(),
        )
        assertEquals("ORD-02", second.orderLabel)
        assertEquals(0L, second.dueCents)
        assertEquals("cash", second.paymentMethod)
    }

    @Test
    fun discountIsCappedAndCodDefaultsToZeroForPaidSale() = runBlocking {
        val rice = product(price = 4_000, stock = 5)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 99_999,
            advanceCents = 4_000,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
        )
        assertEquals(4_000L, sale.discountCents)
        assertEquals(0L, sale.totalCents)
        assertEquals(0L, sale.dueCents)
        assertNull(sale.customerId)
    }

    @Test
    fun saleCannotTakeMoreThanStock() = runBlocking {
        val rice = product(stock = 3)
        try {
            store.createSale(
                items = listOf(rice.id to 4),
                deliveryMethod = "",
                discountCents = 0,
                advanceCents = 0,
                codCents = 0,
                note = "",
                customerId = null,
                newCustomer = null,
            )
            fail("expected a stock error")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("only 3 in stock"))
        }
        assertEquals(3, store.products().first().stock)
    }

    @Test
    fun reverseRestoresStockAndLeavesItReversed() = runBlocking {
        val rice = product(stock = 5)
        val sale = store.createSale(
            items = listOf(rice.id to 2),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim"),
        )
        store.reverseSale(sale.id, "returned", "customer changed mind")

        val reversed = store.sales().sales.first()
        assertTrue(reversed.isReversed)
        assertEquals("returned", reversed.reversalKind)
        assertEquals(5, store.products().first().stock)
        assertEquals(1, store.sales().summary.reversedCount)
        assertEquals(0L, store.sales().summary.totalCents)

        try {
            store.reverseSale(sale.id, "void", "")
            fail("expected a duplicate reverse error")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("already"))
        }
    }

    @Test
    fun customerPaymentReducesTheLedgerBalance() = runBlocking {
        val rice = product(price = 10_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim", phone = "017"),
        )
        val customerId = sale.customerId!!

        var customer = store.customers().first { it.id == customerId }
        assertEquals(10_000L, customer.balanceCents)

        store.addCustomerPayment(customerId, 4_000, "cash", "part payment")
        customer = store.customers().first { it.id == customerId }
        assertEquals(6_000L, customer.balanceCents)
        assertEquals(4_000L, customer.paidCents)

        val detail = store.customerDetail(customerId)
        assertEquals(6_000L, detail.balanceCents)
        assertEquals(6_000L, detail.sales.first().outstandingCents)
        assertEquals(1, detail.payments.size)
    }

    @Test
    fun purchaseAddsStockAndTracksSupplierOwed() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 0)
        val customs = store.createSupplier(NewParty(name = "Karim Traders", phone = "018"))
        val purchase = store.createPurchase(
            items = listOf(PurchaseLineInput(rice.id, 2, 4_000)),
            paidCents = 3_000,
            note = "",
            supplierId = customs.id,
            newSupplier = null,
        )

        assertEquals(8_000L, purchase.totalCents)
        assertEquals(5_000L, purchase.dueCents)
        val stocked = store.products().first()
        assertEquals(2, stocked.stock)
        assertEquals(4_000L, stocked.costCents)

        val supplier = store.suppliers().first()
        assertEquals(8_000L, supplier.purchasedCents)
        assertEquals(5_000L, supplier.owedCents)

        store.addSupplierPayment(supplier.id, 6_000, "cash", "")
        val settledSupplier = store.suppliers().first()
        assertEquals(0L, settledSupplier.owedCents)
        assertEquals(1_000L, settledSupplier.advanceBalanceCents)
    }

    @Test
    fun dashboardTotalsComeFromRealOrders() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 20)
        store.createSale(
            items = listOf(rice.id to 2),
            deliveryMethod = "Pathao",
            discountCents = 0,
            advanceCents = 2_000,
            codCents = 5_000,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim"),
        )
        store.createExpense("Transport", 1_000, "van")

        val dashboard = store.dashboard(SalesRange.TODAY)
        assertEquals(1, dashboard.totals.salesCount)
        assertEquals(10_000L, dashboard.totals.revenueCents)
        assertEquals(6_000L, dashboard.totals.costCents)
        assertEquals(4_000L, dashboard.totals.profitCents)
        assertEquals(1_000L, dashboard.totals.expensesCents)
        assertEquals(3_000L, dashboard.totals.netProfitCents)
        assertEquals("Rice 5kg", dashboard.topProducts.first().name)
        assertTrue(dashboard.receivables.owedCents > 0)
    }

    @Test
    fun walletBalanceFollowsSalesAndTransfers() = runBlocking {
        val cash = store.createAccount("Cash drawer", 0)
        val bkash = store.createAccount("bKash", 0)
        val channel = store.createChannel(bkash.id, "bKash personal")
        val rice = product(price = 10_000, stock = 5)

        store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 10_000,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
            chargeCents = 0,
            flow = MoneyFlow(bkash.id, "bKash", channel.id, "bKash personal"),
        )
        assertEquals(10_000L, store.wallets().account(bkash.id)!!.balanceCents)

        store.createTransfer(
            fromAccountId = bkash.id,
            toAccountId = cash.id,
            channelId = channel.id,
            channelName = "bKash personal",
            amountCents = 4_000,
            discountCents = 0,
            chargeCents = 100,
            note = "cash out",
        )
        val wallets = store.wallets()
        assertEquals(6_000L, wallets.account(bkash.id)!!.balanceCents)
        assertEquals(3_900L, wallets.account(cash.id)!!.balanceCents)
        assertEquals(9_900L, wallets.totalBalanceCents)
        assertEquals(1, wallets.transfers.size)
    }

    @Test
    fun extraChargeAndPurchaseDiscountChangeTotals() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 2),
            deliveryMethod = "",
            discountCents = 1_000,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = null,
            chargeCents = 500,
        )
        assertEquals(10_000L, sale.subtotalCents)
        assertEquals(500L, sale.chargeCents)
        assertEquals(9_500L, sale.totalCents)
        assertEquals(9_500L, sale.dueCents)

        val purchase = store.createPurchase(
            items = listOf(PurchaseLineInput(rice.id, 2, 4_000)),
            paidCents = 0,
            note = "",
            supplierId = null,
            newSupplier = NewParty(name = "Karim Traders"),
            discountCents = 500,
            chargeCents = 200,
        )
        assertEquals(7_700L, purchase.totalCents)
        assertEquals(7_700L, purchase.dueCents)
        assertEquals(500L, purchase.discountCents)
        assertEquals(200L, purchase.chargeCents)
    }

    @Test
    fun expensesKeepDiscountAndChargeOnTheNetAmount() = runBlocking {
        store.createExpense("Transport", 2_000, "van", discountCents = 200, chargeCents = 300)
        val expense = store.expenses().expenses.first()
        assertEquals(2_100L, expense.netCents)
        assertEquals(2_100L, store.expenses().totalCents)
    }

    @Test
    fun deliveryMethodsCanBeAddedRenamedAndDeleted() = runBlocking {
        val before = store.deliveryMethods()
        assertTrue(before.isNotEmpty())

        store.addDeliveryMethod("Paperfly")
        val added = store.deliveryMethods().first { it.name == "Paperfly" }
        store.renameDeliveryMethod(added.id, "Paperfly Express")
        assertTrue(store.deliveryMethods().any { it.name == "Paperfly Express" })

        store.deleteDeliveryMethod(added.id)
        assertTrue(store.deliveryMethods().none { it.id == added.id })
    }

    @Test
    fun customerCanBeEditedAndDeletedButNotWithOrders() = runBlocking {
        val customer = store.createCustomer(NewParty(name = "Rahim", phone = "0171"))
        store.updateCustomer(customer.id, NewParty(name = "Rahim Uddin", phone = "0172", address = "Mirpur"))
        val updated = store.customers().first { it.id == customer.id }
        assertEquals("Rahim Uddin", updated.name)
        assertEquals("Mirpur", updated.address)

        store.deleteCustomer(customer.id)
        assertTrue(store.customers().isEmpty())

        val rice = product(stock = 3)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim", phone = "0181"),
        )
        try {
            store.deleteCustomer(sale.customerId!!)
            fail("expected a delete guard")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("cannot be deleted"))
        }
    }

    @Test
    fun clearEverythingReturnsTheAppToSetup() = runBlocking {
        val rice = product(stock = 4)
        store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim"),
        )
        store.clearEverything()

        assertNull(store.profile())
        assertTrue(store.products().isEmpty())
        assertTrue(store.sales().sales.isEmpty())
        assertTrue(store.customers().isEmpty())
        // Delivery methods survive a data reset so the shop stays usable.
        assertTrue(store.deliveryMethods().isNotEmpty())
    }

    @Test
    fun backupRoundTripsIntoAFreshShop(): Unit = runBlocking {
        val rice = product(stock = 4)
        store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "",
            discountCents = 0,
            advanceCents = 0,
            codCents = 0,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim"),
        )
        val backup = store.backup()
        assertTrue(backup.rowCount > 0)

        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
        val fresh = ShopDatabase(context)
        fresh.writableDatabase
        val freshStore = LocalStore(fresh)
        runBlocking { freshStore.createShop("Empty", "") }
        val rows = freshStore.restoreBackup(backup.raw)

        assertTrue(rows >= 4)
        assertEquals(1, freshStore.products().size)
        assertEquals(1, freshStore.sales().sales.size)
        assertEquals("Test Shop", freshStore.profile()?.shopName)
        fresh.close()
        context.deleteDatabase(ShopDatabase.NAME)
        Unit
    }
}
