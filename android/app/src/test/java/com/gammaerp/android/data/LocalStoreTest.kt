package com.gammaerp.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.data.local.ShopDatabase
import com.gammaerp.android.data.local.StoreException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // No charge was entered, so a return costs the shop nothing on this order.
        store.reverseSale(sale.id, "returned", "returned parcel")
        val returned = store.products().first()
        assertEquals(4, returned.stock)
        assertEquals(4, returned.variants.single().stock)
        assertEquals(0, store.expenses().expenses.size)
    }

    @Test
    fun returnCourierChargeIsRecordedAsAnExpense() = runBlocking {
        val shirt = product(stock = 3)
        val sale = store.createSale(
            items = listOf(shirt.id to 1), deliveryMethod = "Pathao", discountCents = 0,
            advanceCents = 0, codCents = 2_000, deliveryChargeCents = 500,
            note = "", customerId = null, newCustomer = NewParty(name = "Mina"),
        )
        store.reverseSale(sale.id, "returned", "returned parcel", returnChargeCents = 600)
        val expense = store.expenses().expenses.single()
        assertEquals(RETURN_COURIER_CATEGORY, expense.category)
        assertEquals(600L, expense.netCents)
    }

    @Test
    fun creditSalePaymentClearsTheOrderDue() = runBlocking {
        val rice = product(price = 5_000, stock = 5)
        val sale = store.createSale(
            items = listOf(rice.id to 1), deliveryMethod = "Self Pickup", discountCents = 0,
            advanceCents = 0, codCents = 0, note = "pay later", customerId = null,
            newCustomer = NewParty(name = "Credit Customer", phone = "01700000000"),
        )
        assertEquals(5_000L, sale.dueCents)
        val customer = store.customers().first { it.name == "Credit Customer" }
        assertEquals(5_000L, customer.balanceCents)
        store.recordSaleDue(sale.id, 5_000, "cash", 0, "settled later")
        assertEquals(0L, store.sales().sales.first { it.id == sale.id }.dueCents)
        assertEquals(0L, store.customers().first { it.name == "Credit Customer" }.balanceCents)
        assertEquals(1, store.customerDetail(customer.id).payments.size)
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
        // A shop now starts with no partners at all; the setup wizard fills them.
        assertTrue(store.deliveryMethods().isEmpty())

        store.addDeliveryMethod("Paperfly")
        val added = store.deliveryMethods().first { it.name == "Paperfly" }
        store.updateDeliveryMethod(added.id, "Paperfly Express", added.group)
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
        store.addDeliveryMethod("Paperfly")
        store.clearEverything()

        assertNull(store.profile())
        assertTrue(store.products().isEmpty())
        assertTrue(store.sales().sales.isEmpty())
        assertTrue(store.customers().isEmpty())
        // Delivery methods survive a data reset so the shop stays usable.
        assertTrue(store.deliveryMethods().any { it.name == "Paperfly" })
    }

    @Test
    fun migrationV7ToV8KeepsTotalsAndAddsZeroExtra() {
        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
        val path = context.getDatabasePath(ShopDatabase.NAME)
        path.parentFile?.mkdirs()
        val legacy = SQLiteDatabase.openOrCreateDatabase(path, null)
        legacy.execSQL(
            """CREATE TABLE sales (
                 id TEXT PRIMARY KEY, created_at TEXT NOT NULL, order_no INTEGER,
                 subtotal_cents INTEGER NOT NULL DEFAULT 0, discount_cents INTEGER NOT NULL DEFAULT 0,
                 delivery_charge_cents INTEGER NOT NULL DEFAULT 0, charge_cents INTEGER NOT NULL DEFAULT 0,
                 total_cents INTEGER NOT NULL DEFAULT 0, advance_cents INTEGER NOT NULL DEFAULT 0,
                 cod_cents INTEGER NOT NULL DEFAULT 0, cost_cents INTEGER NOT NULL DEFAULT 0,
                 payout_id TEXT, delivery_status TEXT NOT NULL DEFAULT 'PENDING')""",
        )
        legacy.execSQL(
            """CREATE TABLE courier_payouts (
                 id TEXT PRIMARY KEY, created_at TEXT NOT NULL, method TEXT NOT NULL,
                 amount_cents INTEGER NOT NULL DEFAULT 0, expected_cents INTEGER NOT NULL DEFAULT 0)""",
        )
        legacy.execSQL(
            "INSERT INTO sales (id, created_at, order_no, subtotal_cents, delivery_charge_cents, total_cents, cod_cents) " +
                "VALUES ('ORD-01', '2026-01-01T00:00:00Z', 1, 10000, 500, 10500, 10500)",
        )
        legacy.version = 7
        legacy.close()

        val upgraded = ShopDatabase(context)
        val upgradedDb = upgraded.writableDatabase
        upgradedDb.rawQuery("SELECT total_cents, cod_cents, extra_charge_cents, payout_ref FROM sales", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            // The historical numbers must survive the migration byte for byte.
            assertEquals(10_500L, cursor.getLong(0))
            assertEquals(10_500L, cursor.getLong(1))
            assertEquals(0L, cursor.getLong(2))
            assertEquals("", cursor.getString(3))
        }
        upgradedDb.rawQuery("SELECT payout_ref FROM courier_payouts", null).use { cursor ->
            assertEquals(0, cursor.count)
        }
        upgradedDb.rawQuery("PRAGMA table_info(courier_payouts)", null).use { cursor ->
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(1) == "payout_ref") found = true
            assertTrue(found)
        }
        upgraded.close()
    }

    @Test
    fun codCanBeMoreThanTheOrderTotal() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 1_000,
            // The courier collects a round 4,800 although only 4,200 was unpaid.
            codCents = 4_800,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Rahim"),
            deliveryChargeCents = 200,
        )
        assertEquals(5_200L, sale.totalCents) // 5000 + 200 delivery
        assertEquals(4_800L, sale.codCents) // no longer clamped to the unpaid part
        assertEquals(0L, sale.dueCents)
        assertEquals(2_200L, sale.profitCents)

        val reloaded = store.sales().sales.first { it.id == sale.id }
        assertEquals(4_800L, reloaded.codCents)
        assertEquals(0L, reloaded.dueCents)
    }

    @Test
    fun courierOrderCannotBeMarkedPaidByHand() = runBlocking {
        val sale = courierSale()
        try {
            store.setSaleDeliveryStatus(sale.id, DeliveryStatus.PAID)
            fail("expected the courier payment guard")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("courier payout"))
        }
        assertEquals(DeliveryStatus.PENDING, store.sales().sales.first { it.id == sale.id }.deliveryStatus)

        store.setSaleDeliveryStatus(sale.id, DeliveryStatus.IN_TRANSIT)
        store.setSaleDeliveryStatus(sale.id, DeliveryStatus.DELIVERED)
        assertEquals(DeliveryStatus.DELIVERED, store.sales().sales.first { it.id == sale.id }.deliveryStatus)
    }

    @Test
    fun selfPickupOrderCanBeMarkedPaid() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Self Pickup",
            discountCents = 0,
            advanceCents = 0,
            codCents = 5_000,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim"),
        )
        assertEquals(DeliveryStatus.PENDING, sale.deliveryStatus)
        store.setSaleDeliveryStatus(sale.id, DeliveryStatus.PAID)
        assertEquals(DeliveryStatus.PAID, store.sales().sales.first { it.id == sale.id }.deliveryStatus)
    }

    @Test
    fun payoutRefusesASelfPickupOrder() = runBlocking {
        val rice = product(price = 5_000, cost = 3_000, stock = 10)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Self Pickup",
            discountCents = 0,
            advanceCents = 0,
            codCents = 5_000,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim"),
        )
        try {
            store.createPayout(method = "Self Pickup", orderIds = listOf(sale.id), amountCents = 5_000, chargeCents = 0, note = "")
            fail("expected a self pickup payout guard")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("self pickup"))
        }
    }

    @Test
    fun trackingIdTravelsToTheOrderAndItsPayout() = runBlocking {
        val rice = product(price = 10_000, cost = 4_000, stock = 20)
        val sale = store.createSale(
            items = listOf(rice.id to 1),
            deliveryMethod = "Steadfast",
            discountCents = 0,
            advanceCents = 0,
            codCents = 10_000,
            note = "",
            customerId = null,
            newCustomer = NewParty(name = "Karim"),
            trackingId = "STF-1234",
        )
        assertEquals("STF-1234", sale.trackingId)
        assertEquals("STF-1234", store.sales().sales.first { it.id == sale.id }.trackingId)
        assertEquals("STF-1234", store.courier().awaiting.first { it.id == sale.id }.trackingId)

        store.createPayout(method = "Steadfast", orderIds = listOf(sale.id), amountCents = 10_000, chargeCents = 0, note = "")
        val payout = store.courier().payouts.first()
        assertEquals(listOf("STF-1234"), payout.orders.map { it.trackingId })
    }

    private suspend fun courierSale(deliveryCharge: Long = 0): Sale = store.createSale(
        items = listOf(product(price = 10_000, cost = 4_000, stock = 20).id to 1),
        deliveryMethod = "Steadfast",
        discountCents = 0,
        advanceCents = 0,
        codCents = 10_000 + deliveryCharge,
        note = "",
        customerId = null,
        newCustomer = NewParty(name = "Karim"),
        deliveryChargeCents = deliveryCharge,
    )

    @Test
    fun payoutSettlesOrdersAndStampsRef() = runBlocking {
        val sale = courierSale(deliveryCharge = 1_000)
        val payout = store.createPayout(
            method = "Steadfast",
            orderIds = listOf(sale.id),
            amountCents = sale.codCents - 1_000,
            chargeCents = 0,
            note = "",
            serviceFeeMode = "FIXED",
            serviceFeeCents = 0,
            payoutRef = "STF-77",
        )
        assertEquals("STF-77", payout.payoutRef)

        val settled = store.sales().sales.first { it.id == sale.id }
        assertEquals("STF-77", settled.payoutRef)
        assertEquals(DeliveryStatus.PAID, settled.deliveryStatus)
        assertNotNull(settled.payoutId)
    }

    @Test
    fun payoutListExcludesPaidAndReversed() = runBlocking {
        val paid = courierSale()
        val open = courierSale()
        store.createPayout(
            method = "Steadfast",
            orderIds = listOf(paid.id),
            amountCents = paid.codCents,
            chargeCents = 0,
            note = "",
        )
        val returned = courierSale()
        store.reverseSale(returned.id, "returned", "customer refused")

        val awaiting = store.courier().awaiting.map { it.id }
        assertTrue(awaiting.contains(open.id))
        assertFalse(awaiting.contains(paid.id))
        assertFalse(awaiting.contains(returned.id))
    }

    @Test
    fun reversingPaidOrderAsksToVoidPayout() = runBlocking {
        val sale = courierSale()
        store.createPayout(
            method = "Steadfast",
            orderIds = listOf(sale.id),
            amountCents = sale.codCents,
            chargeCents = 0,
            note = "",
            payoutRef = "STF-9",
        )
        try {
            store.reverseSale(sale.id, "void", "mistake")
            fail("expected a reversal guard")
        } catch (expected: StoreException) {
            assertTrue(expected.message.orEmpty().contains("Void the payout"))
        }
    }

    @Test
    fun emptyShopRequiresWizard() = runBlocking {
        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
        val freshDb = ShopDatabase(context)
        freshDb.writableDatabase
        val fresh = LocalStore(freshDb)

        assertTrue(fresh.needsSetup())
        fresh.completeSetup(
            shopName = "Gamma Store",
            ownerName = "Ayesha",
            accountName = "Shop cash",
            openingCents = 5_000,
            deliveryPartners = listOf("Steadfast", "Pathao"),
            expenseCategories = listOf("Rent"),
            lockEnabled = true,
            orderPrefix = "GS",
            pickupNames = listOf("Pickup"),
        )
        assertFalse(fresh.needsSetup())
        assertEquals("Gamma Store", fresh.profile()?.shopName)
        assertEquals(listOf("Steadfast", "Pathao", "Pickup"), fresh.deliveryMethods().map { it.name })
        assertEquals(
            listOf(true, true, false),
            fresh.deliveryMethods().map { it.isCourier },
        )
        assertEquals(listOf("Rent"), fresh.expenseCategories())
        assertEquals("1", fresh.flag("setup_done"))
        assertEquals("GS", fresh.flag("order_prefix"))
        assertEquals("Pickup", fresh.flag("self_pickup_partner"))
        freshDb.close()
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
