package com.gammaerp.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.ShopDatabase
import com.gammaerp.android.data.sync.RemoteRow
import com.gammaerp.android.data.sync.SyncEngine
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The sync engine must never change a number the shop already trusted. These
 * tests replay a pull without a network and check the merge rules directly.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SyncTest {

    private lateinit var context: Context
    private lateinit var db: ShopDatabase
    private lateinit var store: LocalStore
    private lateinit var prefs: Prefs
    private lateinit var engine: SyncEngine

    private val newer = "2999-01-01T00:00:00.000Z"
    private val older = "2000-01-01T00:00:00.000Z"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(ShopDatabase.NAME)
        db = ShopDatabase(context)
        db.writableDatabase
        store = LocalStore(db)
        prefs = Prefs(context)
        engine = SyncEngine(context, store, prefs)
        runBlocking { store.createShop("Test Shop", "Ayesha") }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(ShopDatabase.NAME)
    }

    private suspend fun product(stock: Int = 10): Product = store.createProduct(
        ProductInput(name = "Rice 5kg", sku = "RIC", priceCents = 5_000, costCents = 3_000, openingStock = stock),
    )

    private fun outbox(table: String): List<Pair<String, String>> =
        db.readableDatabase.rawQuery(
            "SELECT row_id, changed_at FROM sync_outbox WHERE table_name = ?",
            arrayOf(table),
        ).use { cursor ->
            val rows = ArrayList<Pair<String, String>>()
            while (cursor.moveToNext()) rows += cursor.getString(0) to cursor.getString(1)
            rows
        }

    private fun outboxCount(): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM sync_outbox", null)
            .use { it.moveToFirst(); it.getInt(0) }

    private fun productRow(id: Int, name: String, stock: Int): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("sku", "REM")
        .put("category", "")
        .put("price_cents", 5_000)
        .put("cost_cents", 3_000)
        .put("stock", stock)
        .put("low_stock", 5)
        .put("active", 1)
        .put("image_uri", "")
        .put("created_at", "2026-01-01T00:00:00.000Z")

    @Test
    fun everyWriteEntersTheOutbox() = runBlocking {
        val rice = product()
        val rows = outbox("products").filter { it.first == rice.id.toString() }
        // One entry per record: a second edit replaces the first instead of queueing twice.
        assertEquals(1, rows.size)
        assertTrue(outbox("stock_movements").isNotEmpty())
    }

    @Test
    fun remoteWritesAreNotQueuedBackToTheServer() = runBlocking {
        val rice = product()
        val before = outboxCount()
        db.writableDatabase.execSQL("INSERT OR REPLACE INTO sync_suppress (id) VALUES (1)")
        db.writableDatabase.execSQL(
            "INSERT INTO products (name, created_at) VALUES ('From the other phone', '2026-01-01T00:00:00.000Z')",
        )
        db.writableDatabase.execSQL("DELETE FROM sync_suppress")
        assertEquals(before, outboxCount())
        assertTrue(rice.id > 0)
    }

    @Test
    fun newerRemoteEditWinsAndOlderOneIsIgnored() = runBlocking {
        val rice = product()

        val skippedOlder = store.transaction { database ->
            engine.applyRemote(
                database,
                listOf(RemoteRow("products", rice.id.toString(), productRow(rice.id, "Older name", 10), false, older)),
            )
        }
        assertEquals(1, skippedOlder)
        assertEquals("Rice 5kg", store.products().firstOrNull { it.id == rice.id }?.name)

        val skippedNewer = store.transaction { database ->
            engine.applyRemote(
                database,
                listOf(RemoteRow("products", rice.id.toString(), productRow(rice.id, "Newer name", 10), false, newer)),
            )
        }
        assertEquals(0, skippedNewer)
        assertEquals("Newer name", store.products().firstOrNull { it.id == rice.id }?.name)
        // The clash is kept as a conflict for the owner to decide, not dropped.
        assertTrue(
            engine.conflicts().any { it.table == "products" && it.rowId == rice.id.toString() },
        )
    }

    @Test
    fun stockIsCountedHereAndRemoteMovementsAddOnce() = runBlocking {
        val rice = product(stock = 10)

        store.transaction { database ->
            engine.applyRemote(
                database,
                listOf(RemoteRow("products", rice.id.toString(), productRow(rice.id, "Rice 5kg", 99), false, newer)),
            )
        }
        assertEquals(10, store.products().firstOrNull { it.id == rice.id }?.stock)

        val movement = JSONObject()
            .put("id", 9001)
            .put("product_id", rice.id)
            .put("qty_delta", 3)
            .put("reason", "sale")
            .put("supplier", "")
            .put("note", "")
            .put("created_at", "2026-01-02T00:00:00.000Z")
        store.transaction { database ->
            engine.applyRemote(database, listOf(RemoteRow("stock_movements", "9001", movement, false, newer)))
        }
        assertEquals(13, store.products().firstOrNull { it.id == rice.id }?.stock)

        // Pulling the same movement again must not add it twice.
        store.transaction { database ->
            engine.applyRemote(database, listOf(RemoteRow("stock_movements", "9001", movement, false, newer)))
        }
        assertEquals(13, store.products().firstOrNull { it.id == rice.id }?.stock)
    }

    @Test
    fun orderCounterOnlyMovesForward() = runBlocking {
        store.transaction { database ->
            engine.applyRemote(
                database,
                listOf(RemoteRow("settings", "order_seq", JSONObject().put("key", "order_seq").put("value", "5000000"), false, newer)),
            )
        }
        assertEquals("5000000", store.flag("order_seq"))

        store.transaction { database ->
            engine.applyRemote(
                database,
                listOf(RemoteRow("settings", "order_seq", JSONObject().put("key", "order_seq").put("value", "3"), false, newer)),
            )
        }
        // A lower counter is not an error, it is simply never used.
        assertEquals("5000000", store.flag("order_seq"))
    }

    @Test
    fun deletedRemoteRowLeavesLocalData() = runBlocking {
        val rice = product()
        store.transaction { database ->
            engine.applyRemote(database, listOf(RemoteRow("products", rice.id.toString(), null, true, newer)))
        }
        assertNull(store.products().firstOrNull { it.id == rice.id })
    }

    @Test
    fun uploadedRowCarriesEveryColumn() = runBlocking {
        val rice = product()
        val json = engine.rowForTest(db.readableDatabase, "products", rice.id.toString())
        assertNotNull(json)
        assertEquals("Rice 5kg", json!!.getString("name"))
        assertTrue(json.has("price_cents"))
        assertTrue(json.has("created_at"))
    }

    @Test
    fun migrationV8ToV9AddsTheOutboxAndKeepsEveryRow() = runBlocking {
        val rice = product(stock = 7)
        val total = store.sales().summary.totalCents
        db.close()

        // Put the file back to version 8: same data, none of the sync objects.
        val path = context.getDatabasePath(ShopDatabase.NAME)
        val raw = SQLiteDatabase.openOrCreateDatabase(path, null)
        raw.rawQuery("SELECT name FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'sync_%'", null).use { cursor ->
            val names = ArrayList<String>()
            while (cursor.moveToNext()) names += cursor.getString(0)
            names.forEach { raw.execSQL("DROP TRIGGER IF EXISTS $it") }
        }
        raw.execSQL("DROP TABLE IF EXISTS sync_outbox")
        raw.execSQL("DROP TABLE IF EXISTS sync_versions")
        raw.execSQL("DROP TABLE IF EXISTS sync_suppress")
        raw.version = 8
        raw.close()

        val upgraded = ShopDatabase(context)
        val upgradedDb = upgraded.writableDatabase
        upgradedDb.rawQuery("SELECT name, stock FROM products WHERE id = ?", arrayOf(rice.id.toString())).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Rice 5kg", cursor.getString(0))
            assertEquals(7, cursor.getInt(1))
        }
        upgradedDb.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name = 'sync_ai_products'",
            null,
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }

        val reopened = LocalStore(upgraded)
        assertEquals(total, reopened.sales().summary.totalCents)
        reopened.createProduct(ProductInput(name = "Lentil", priceCents = 1_000, openingStock = 2))
        upgradedDb.rawQuery("SELECT COUNT(*) FROM sync_outbox WHERE table_name = 'products'", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.getInt(0) >= 1)
        }
        upgraded.close()
    }
}
