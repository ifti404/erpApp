package com.gammaerp.android.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.data.local.ShopDatabase
import com.gammaerp.android.data.sync.SyncEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Outside payments are money: a wrong one must be correctable, and two phones
 * must never mint the same id for one.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OtherPaymentTest {

    private lateinit var context: Context
    private lateinit var db: ShopDatabase
    private lateinit var store: LocalStore
    private lateinit var engine: SyncEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(ShopDatabase.NAME)
        db = ShopDatabase(context)
        db.writableDatabase
        store = LocalStore(db)
        engine = SyncEngine(context, store, Prefs(context))
        runBlocking { store.createShop("Test Shop", "Ayesha") }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
    }

    @Test
    fun editingAndDeletingMovesTheWalletBack() = runBlocking {
        val account = store.createAccount("Cash", 100_000)
        val flow = MoneyFlow(account.id, account.name)
        val id = store.addOtherPayment("OUT", 20_000, 0, flow, "diesel")

        assertEquals(80_000L, store.wallets().account(account.id)!!.balanceCents)

        store.updateOtherPayment(id, "OUT", 5_000, 0, flow, "diesel tank")
        assertEquals(95_000L, store.wallets().account(account.id)!!.balanceCents)
        assertEquals("diesel tank", store.otherPayments().first().note)
        assertEquals(id, store.otherPayments().first().id)

        val before = store.dataChanges.value
        store.deleteOtherPayment(id)
        assertTrue("a delete must reach open screens", store.dataChanges.value > before)
        assertTrue(store.otherPayments().isEmpty())
        assertEquals(100_000L, store.wallets().account(account.id)!!.balanceCents)
    }

    @Test
    fun outsidePaymentsFollowTheDeviceIdBlock() = runBlocking {
        engine.raiseFloorForTest(db.writableDatabase, 1)
        val incoming = store.addOtherPayment("IN", 1_000, 0)
        val outgoing = store.addOtherPayment("OUT", 1_000, 0)
        // Phone 1 starts at a million, so phone 0 can never mint the same id.
        assertEquals("OIN-1000001", incoming)
        assertEquals("OOU-1000001", outgoing)
    }

    @Test
    fun dayCloseIsNoLongerSyncedButStillBackedUp() = runBlocking {
        assertFalse(
            "day close is gone from the app, so it must not ride along in every sync",
            ShopDatabase.syncTables().any { it.first == "day_closes" },
        )
        assertTrue(
            "an older shop's day closes must survive a backup and restore",
            store.backup().raw.contains("day_closes"),
        )
    }
}
