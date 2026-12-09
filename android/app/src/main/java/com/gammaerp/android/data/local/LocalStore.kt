package com.gammaerp.android.data.local

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.gammaerp.android.data.BackupDocument
import com.gammaerp.android.data.COURIER_GROUP
import com.gammaerp.android.data.CourierData
import com.gammaerp.android.data.CourierMethod
import com.gammaerp.android.data.CourierPayout
import com.gammaerp.android.data.CashflowEntry
import com.gammaerp.android.data.DeliveryStatus
import com.gammaerp.android.data.Customer
import com.gammaerp.android.data.CustomerDetail
import com.gammaerp.android.data.DashboardData
import com.gammaerp.android.data.DashboardTotals
import com.gammaerp.android.data.Debtor
import com.gammaerp.android.data.Expense
import com.gammaerp.android.data.ExpensePage
import com.gammaerp.android.data.KpiMode
import com.gammaerp.android.data.Movement
import com.gammaerp.android.data.OtherPayment
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Payment
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.ProductInput
import com.gammaerp.android.data.ProductVariant
import com.gammaerp.android.data.ProductVariantInput
import com.gammaerp.android.data.Purchase
import com.gammaerp.android.data.PurchaseItem
import com.gammaerp.android.data.ActivityEntry
import com.gammaerp.android.data.CourierDayLine
import com.gammaerp.android.data.DaySummary
import com.gammaerp.android.data.ProfileInfo
import com.gammaerp.android.data.PurchaseLineInput
import com.gammaerp.android.data.RETURN_COURIER_CATEGORY
import com.gammaerp.android.data.SearchHit
import com.gammaerp.android.data.PurchasesPage
import com.gammaerp.android.data.Receivables
import com.gammaerp.android.data.Sale
import com.gammaerp.android.data.SaleItem
import com.gammaerp.android.data.SaleEditLine
import com.gammaerp.android.data.SalesPage
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.data.SalesSummary
import com.gammaerp.android.data.SeriesPoint
import com.gammaerp.android.data.Supplier
import com.gammaerp.android.data.TopProduct
import com.gammaerp.android.domain.money
import com.gammaerp.android.domain.quantityLabel
import com.gammaerp.android.data.Transfer
import com.gammaerp.android.data.WalletAccount
import com.gammaerp.android.data.WalletChannel
import com.gammaerp.android.data.WalletData
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One way an order reaches the customer. [group] is the whole story: only a
 * method in the Courier group waits for a payout and appears on the courier screen.
 */
data class DeliveryMethod(
    val id: Int,
    val name: String,
    val group: String = COURIER_GROUP,
) {
    val isCourier: Boolean get() = group.equals(COURIER_GROUP, ignoreCase = true)
}
private data class SaleLineDraft(val product: Product, val variantId: Int?, val variantLabel: String, val qty: Int, val lineTotal: Long, val unitCostCents: Long = product.costCents)

/** A problem the owner can fix (empty name, not enough stock, and so on). */
class StoreException(message: String) : Exception(message)

data class ShopProfile(val shopName: String, val ownerName: String)

/**
 * Which wallet (and which of that wallet's channels) moved the money for a
 * record. The names are snapshotted so history stays readable after a rename.
 */
data class MoneyFlow(
    val accountId: Int? = null,
    val accountName: String = "",
    val channelId: Int? = null,
    val channelName: String = "",
)

/**
 * Every read and write the app needs, backed by the on-device SQLite database.
 *
 * The arithmetic mirrors the Worker the web app talks to: money in poisha,
 * Dhaka day boundaries, FIFO payment allocation, one transaction per order.
 * Nothing here touches the network.
 */
@Singleton
class LocalStore @Inject constructor(
    private val helper: ShopDatabase,
) {

    private val mutex = Mutex()

    /**
     * Bumped after every successful write. Derived data (receivables, debtor
     * rows) is memoised against it instead of being recomputed on every screen.
     */
    @Volatile
    private var revision: Long = 0

    private var receivablesCache: Pair<Long, Map<Int, Receivable>>? = null

    /** Bumped whenever the shop details change, so the app shell can refresh. */
    private val _shopRevision = MutableStateFlow(0)
    val shopChanges: StateFlow<Int> = _shopRevision.asStateFlow()

    /**
     * Bumped after every write, sync included. Screens listen to it so a pull
     * from the other phone shows up without leaving the screen.
     */
    private val _dataRevision = MutableStateFlow(0L)
    val dataChanges: StateFlow<Long> = _dataRevision.asStateFlow()

    /* ------------------------------------------------------------- plumbing */

    /**
     * The order prefix and the self-pickup name live in settings, but every sale
     * row needs them. Read once per operation instead of once per row.
     */
    @Volatile
    private var orderPrefix: String = "ORD"

    @Volatile
    private var selfPickupPartner: String = "Self Pickup"

    private fun refreshSettings(db: SQLiteDatabase) {
        orderPrefix = setting(db, "order_prefix")?.trim()?.takeIf { it.isNotBlank() } ?: "ORD"
        selfPickupPartner = setting(db, "self_pickup_partner")?.trim()?.takeIf { it.isNotBlank() } ?: "Self Pickup"
    }

    private suspend fun <T> read(block: (SQLiteDatabase) -> T): T =
        withContext(Dispatchers.IO) {
            val db = helper.readableDatabase
            refreshSettings(db)
            block(db)
        }

    private suspend fun <T> write(block: (SQLiteDatabase) -> T): T = mutex.withLock {
        withContext(Dispatchers.IO) {
            val db = helper.writableDatabase
            refreshSettings(db)
            db.beginTransaction()
            try {
                val result = block(db)
                db.setTransactionSuccessful()
                revision += 1
                _dataRevision.value = revision
                result
            } finally {
                db.endTransaction()
            }
        }
    }

    /** The sync engine runs its own batches through the same lock and transaction. */
    suspend fun <T> transaction(block: (SQLiteDatabase) -> T): T = write(block)

    suspend fun <T> query(block: (SQLiteDatabase) -> T): T = read(block)

    private fun setting(db: SQLiteDatabase, key: String): String? =
        db.rawQuery("SELECT value FROM settings WHERE key = ?", arrayOf(key)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun transactionTimestamp(value: String?): String {
        if (value.isNullOrBlank()) return nowIso()
        return runCatching { Instant.parse(value).toString() }
            .getOrElse { throw StoreException("Choose a valid transaction date and time.") }
    }

    private fun putSetting(db: SQLiteDatabase, key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        db.insertWithConflict("settings", values)
    }

    private fun SQLiteDatabase.insertWithConflict(table: String, values: ContentValues) {
        insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun ContentValues.putFlow(flow: MoneyFlow) {
        if (flow.accountId == null) putNull("account_id") else put("account_id", flow.accountId)
        put("account_name", flow.accountName.trim().take(80))
        if (flow.channelId == null) putNull("channel_id") else put("channel_id", flow.channelId)
        put("channel_name", flow.channelName.trim().take(60))
    }

    /**
     * One shop-wide order number. The stored counter is shared through sync and
     * only moves forward; the highest order already on this phone is the floor, so
     * a phone that has been offline still never repeats a number it can see.
     */
    private fun nextOrderNo(db: SQLiteDatabase): Int {
        val stored = setting(db, "order_seq")?.toIntOrNull() ?: 0
        val used = db.rawQuery("SELECT COALESCE(MAX(order_no), 0) FROM sales", null)
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val next = maxOf(stored, used) + 1
        putSetting(db, "order_seq", next.toString())
        return next
    }

    /**
     * Only the second phone onwards adds its device number to a record id. Both
     * phones can mint ORD-000005 while offline; the row ids then stay apart, and
     * the shared counter keeps the visible numbers moving forward.
     */
    private fun deviceSuffix(db: SQLiteDatabase): String {
        val index = setting(db, ShopDatabase.DEVICE_INDEX_KEY)?.toIntOrNull() ?: 0
        return if (index > 0) "-$index" else ""
    }

    /** The group a delivery method belongs to, for the order being written now. */
    private fun deliveryGroupFor(db: SQLiteDatabase, method: String): String {
        val clean = method.trim()
        if (clean.isEmpty()) return ""
        val saved = db.rawQuery(
            "SELECT group_name FROM delivery_methods WHERE name = ? COLLATE NOCASE",
            arrayOf(clean),
        ).use { if (it.moveToFirst()) it.getString(0).orEmpty().ifBlank { COURIER_GROUP } else null }
        if (saved != null) return saved
        // No such method on this phone (deleted, or an order from the other phone):
        // fall back to the one rule older shops had.
        return if (clean.equals(selfPickupPartner, ignoreCase = true)) "Pickup" else COURIER_GROUP
    }

    private fun nextTransactionId(db: SQLiteDatabase, prefix: String, table: String): String {
        val key = "id_seq_$prefix"
        val stored = setting(db, key)?.toLongOrNull() ?: 0L
        val imported = db.rawQuery(
            "SELECT COALESCE(MAX(CAST(SUBSTR(id, ?) AS INTEGER)), 0) FROM $table WHERE id LIKE ?",
            arrayOf((prefix.length + 2).toString(), "$prefix-%"),
        ).use { cursor -> cursor.moveToFirst(); cursor.getLong(0) }
        val next = maxOf(stored, imported) + 1
        putSetting(db, key, next.toString())
        return "$prefix-${next.toString().padStart(2, '0')}"
    }

    private fun productById(db: SQLiteDatabase, id: Int): Product? =
        db.rawQuery("SELECT * FROM products WHERE id = ?", arrayOf(id.toString())).use { cursor ->
            if (cursor.moveToFirst()) cursor.toProduct() else null
        }

    /* ---------------------------------------------------------- shop profile */

    suspend fun profile(): ShopProfile? = read { db ->
        val name = setting(db, "shop_name")?.takeIf { it.isNotBlank() } ?: return@read null
        ShopProfile(shopName = name, ownerName = setting(db, "owner_name").orEmpty())
    }

    suspend fun createShop(shopName: String, ownerName: String) = write { db ->
        val name = shopName.trim().take(80)
        if (name.isEmpty()) throw StoreException("Give the shop a name.")
        putSetting(db, "shop_name", name)
        putSetting(db, "owner_name", ownerName.trim().take(80))
        putSetting(db, "setup_done", "1")
        _shopRevision.value += 1
    }

    /**
     * True only for a shop that has never been set up and holds no records.
     * An install that already has data skips the wizard and keeps everything.
     */
    suspend fun needsSetup(): Boolean = read { db ->
        if (setting(db, "setup_done") == "1") return@read false
        listOf("products", "customers", "sales", "accounts").all { table ->
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0) == 0
            }
        }
    }

    /**
     * The wizard's only write: the shop identity, its first account, the partners,
     * the expense categories, the lock and the order prefix, in one transaction.
     */
    suspend fun completeSetup(
        shopName: String,
        ownerName: String,
        accountName: String,
        openingCents: Long,
        deliveryPartners: List<String>,
        /** Non-courier ways the shop hands an order over: pickup, home delivery, … */
        pickupNames: List<String> = emptyList(),
        expenseCategories: List<String>,
        lockEnabled: Boolean,
        orderPrefix: String,
    ) = write { db ->
        val name = shopName.trim().take(80)
        if (name.isEmpty()) throw StoreException("Give the shop a name.")
        putSetting(db, "shop_name", name)
        putSetting(db, "owner_name", ownerName.trim().take(80))
        putSetting(db, "setup_done", "1")
        putSetting(db, "app_lock", if (lockEnabled) "1" else "0")
        val prefix = orderPrefix.trim().uppercase().filter { it.isLetterOrDigit() }.take(6).ifBlank { "ORD" }
        putSetting(db, "order_prefix", prefix)
        // Older orders are still matched against this one name, so keep it set.
        putSetting(db, "self_pickup_partner", pickupNames.firstOrNull { it.isNotBlank() } ?: "Self Pickup")

        val account = accountName.trim().take(80)
        if (account.isNotEmpty()) {
            db.insertOrThrow(
                "accounts",
                null,
                ContentValues().apply {
                    put("name", account)
                    put("opening_cents", maxOf(0, openingCents))
                    put("created_at", nowIso())
                },
            )
        }
        deliveryPartners.map { it.trim().take(40) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .forEachIndexed { index, partner ->
                db.insertOrThrow(
                    "delivery_methods",
                    null,
                    ContentValues().apply {
                        put("name", partner)
                        put("position", index)
                        put("group_name", COURIER_GROUP)
                    },
                )
            }
        // The pickup names come from their own list and are never courier orders.
        pickupNames.map { it.trim().take(40) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .filter { name -> deliveryPartners.none { it.trim().equals(name, ignoreCase = true) } }
            .forEachIndexed { index, name ->
                db.insertOrThrow(
                    "delivery_methods",
                    null,
                    ContentValues().apply {
                        put("name", name)
                        put("position", deliveryPartners.size + index)
                        put("group_name", "Pickup")
                    },
                )
            }
        expenseCategories.map { it.trim().take(60) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .forEachIndexed { index, category -> insertExpenseCategory(db, category, index) }
        _shopRevision.value += 1
    }

    /* --------------------------------------------------- expense categories */

    suspend fun expenseCategories(): List<String> = read { db ->
        db.rawQuery("SELECT name FROM expense_categories ORDER BY position ASC, name COLLATE NOCASE ASC", null)
            .rows { it.getString(0) }
            .filter { it.isNotBlank() }
    }

    suspend fun addExpenseCategory(name: String) = write { db ->
        insertExpenseCategory(db, name, null)
    }

    suspend fun deleteExpenseCategory(name: String) = write { db ->
        db.execSQL("DELETE FROM expense_categories WHERE name = ? COLLATE NOCASE", arrayOf(name.trim().take(60)))
    }

    private fun insertExpenseCategory(db: SQLiteDatabase, name: String, position: Int?) {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) throw StoreException("Give the category a name.")
        val exists = db.rawQuery("SELECT id FROM expense_categories WHERE name = ? COLLATE NOCASE", arrayOf(clean))
            .use { it.moveToFirst() }
        if (exists) throw StoreException("$clean is already in the list.")
        val next = position ?: db.rawQuery("SELECT COALESCE(MAX(position), 0) + 1 FROM expense_categories", null)
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
        db.insertOrThrow(
            "expense_categories",
            null,
            ContentValues().apply {
                put("name", clean)
                put("position", next)
            },
        )
    }

    suspend fun renameShop(name: String) = write { db ->
        val clean = name.trim().take(80)
        if (clean.isEmpty()) throw StoreException("Shop name is required.")
        putSetting(db, "shop_name", clean)
        _shopRevision.value += 1
    }

    suspend fun renameOwner(name: String) = write { db ->
        putSetting(db, "owner_name", name.trim().take(80))
        _shopRevision.value += 1
    }

    /* -------------------------------------------------------------- products */

    suspend fun products(includeInactive: Boolean = false, query: String = ""): List<Product> = read { db ->
        val term = query.trim()
        val like = "%$term%"
        val activeClause = if (includeInactive) "" else " AND active = 1"
        db.rawQuery(
            "SELECT * FROM products WHERE (? = '' OR name LIKE ? OR sku LIKE ? OR category LIKE ?)$activeClause " +
                "ORDER BY name COLLATE NOCASE ASC",
            arrayOf(term, like, like, like),
        ).rows { it.toProduct() }.map { it.copy(variants = loadVariants(db, it.id)) }
    }

    suspend fun createProduct(input: ProductInput): Product = write { db ->
        val name = input.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Product name is required.")
        val now = nowIso()
        val stock = input.variants.takeIf { it.isNotEmpty() }?.sumOf { maxOf(0, it.stock) } ?: input.openingStock
        val values = ContentValues().apply {
            put("name", name)
            put("sku", input.sku.trim().take(40))
            put("category", input.category.trim().take(60))
            put("price_cents", maxOf(0, input.priceCents))
            put("cost_cents", maxOf(0, input.costCents))
            put("stock", stock)
            put("low_stock", maxOf(0, input.lowStock))
            put("active", 1)
            put("image_uri", input.imageUri)
            put("created_at", now)
        }
        val id = db.insertOrThrow("products", null, values)
        replaceVariants(db, id.toInt(), input.variants)
        if (stock != 0) {
            movement(db, id.toInt(), stock, "opening", maxOf(0, input.costCents), "", "Opening stock", now)
        }
        productById(db, id.toInt())?.copy(variants = loadVariants(db, id.toInt())) ?: throw StoreException("Could not save the product.")
    }

    suspend fun updateProduct(id: Int, input: ProductInput): Product = write { db ->
        val current = productById(db, id)?.copy(variants = loadVariants(db, id)) ?: throw StoreException("Product not found.")
        val name = input.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Product name is required.")
        val variantInventory = input.variants.filter { it.label.isNotBlank() }
        val updatedStock = variantInventory.takeIf { it.isNotEmpty() }?.sumOf { maxOf(0, it.stock) } ?: current.stock
        val stockDelta = updatedStock - current.stock
        val values = ContentValues().apply {
            put("name", name)
            put("sku", input.sku.trim().take(40))
            put("category", input.category.trim().take(60))
            put("price_cents", maxOf(0, input.priceCents))
            put("cost_cents", maxOf(0, input.costCents))
            put("low_stock", maxOf(0, input.lowStock))
            put("active", if (input.active) 1 else 0)
            put("image_uri", input.imageUri)
            if (current.variants.isNotEmpty() || variantInventory.isNotEmpty()) put("stock", updatedStock)
        }
        db.update("products", values, "id = ?", arrayOf(id.toString()))
        replaceVariants(db, id, input.variants)
        if (stockDelta != 0) movement(db, id, stockDelta, "variant_edit", null, "", "Variant stock updated", nowIso())
        productById(db, current.id)?.copy(variants = loadVariants(db, current.id)) ?: throw StoreException("Could not save the product.")
    }

    private fun replaceVariants(db: SQLiteDatabase, productId: Int, variants: List<ProductVariantInput>) {
        val old = loadVariants(db, productId)
        val keptIds = variants.mapNotNull { it.id }.toSet()
        old.filter { it.id !in keptIds }.forEach { variant ->
            val activeOrders = db.rawQuery("SELECT COUNT(*) FROM sale_items si JOIN sales s ON s.id=si.sale_id WHERE si.variant_id=? AND s.reversed_at IS NULL", arrayOf(variant.id.toString())).use { c -> c.moveToFirst(); c.getInt(0) }
            if (activeOrders > 0) throw StoreException("${variant.label} has active orders, so keep it until those orders are closed.")
            db.delete("product_variants", "id = ?", arrayOf(variant.id.toString()))
        }
        variants.filter { it.label.isNotBlank() }.forEach { variant ->
            val values = ContentValues().apply {
                put("product_id", productId); put("label", variant.label.trim().take(80))
                put("sku", variant.sku.trim().take(40)); put("stock", maxOf(0, variant.stock))
                put("attributes", variant.attributes.trim().take(160))
            }
            if (variant.id != null && old.any { it.id == variant.id }) db.update("product_variants", values, "id = ?", arrayOf(variant.id.toString()))
            else db.insertOrThrow("product_variants", null, values)
        }
    }

    private fun loadVariants(db: SQLiteDatabase, productId: Int): List<ProductVariant> = db.rawQuery(
        "SELECT * FROM product_variants WHERE product_id = ? ORDER BY id", arrayOf(productId.toString()),
    ).rows { ProductVariant(it.int("id"), it.text("label"), it.text("sku"), it.int("stock"), it.text("attributes")) }

    suspend fun addStock(
        id: Int,
        qtyDelta: Int,
        unitCostCents: Long? = null,
        supplier: String = "",
        note: String = "",
    ): Product = write { db ->
        val product = productById(db, id) ?: throw StoreException("Product not found.")
        val variants = loadVariants(db, id)
        if (variants.isNotEmpty()) throw StoreException("Adjust stock on each product variant from Edit product.")
        if (qtyDelta == 0) throw StoreException("Enter how many units to add or remove.")
        if (product.stock + qtyDelta < 0) {
            throw StoreException("Only ${product.stock} in stock — stock cannot go below zero.")
        }
        val now = nowIso()
        val cost = unitCostCents?.let { maxOf(0, it) }
        if (cost != null) {
            db.execSQL(
                "UPDATE products SET stock = stock + ?, cost_cents = ? WHERE id = ?",
                arrayOf<Any?>(qtyDelta, cost, id),
            )
        } else {
            db.execSQL("UPDATE products SET stock = stock + ? WHERE id = ?", arrayOf<Any?>(qtyDelta, id))
        }
        movement(
            db = db,
            productId = id,
            delta = qtyDelta,
            reason = if (qtyDelta > 0) "stock_in" else "adjust",
            unitCostCents = cost,
            supplier = supplier.trim().take(80),
            note = note.trim().take(160),
            now = now,
        )
        productById(db, id) ?: throw StoreException("Could not update the stock.")
    }

    suspend fun movements(id: Int): List<Movement> = read { db ->
        db.rawQuery(
            "SELECT * FROM stock_movements WHERE product_id = ? ORDER BY created_at DESC, id DESC LIMIT 12",
            arrayOf(id.toString()),
        ).rows { it.toMovement() }
    }

    private fun movement(
        db: SQLiteDatabase,
        productId: Int,
        delta: Int,
        reason: String,
        unitCostCents: Long?,
        supplier: String,
        note: String,
        now: String,
    ) {
        val values = ContentValues().apply {
            put("product_id", productId)
            put("qty_delta", delta)
            put("reason", reason)
            if (unitCostCents == null) putNull("unit_cost_cents") else put("unit_cost_cents", unitCostCents)
            put("supplier", supplier)
            put("note", note)
            put("created_at", now)
        }
        db.insertOrThrow("stock_movements", null, values)
    }

    /* -------------------------------------------------------------- parties */

    suspend fun customers(query: String = ""): List<Customer> = read { db ->
        val term = query.trim()
        val like = "%$term%"
        val receivables = loadReceivables(db)
        db.rawQuery(
            """SELECT c.*,
                 COALESCE((SELECT SUM(MAX(0, s.total_cents - s.advance_cents - s.cod_cents))
                           FROM sales s WHERE s.customer_id = c.id AND s.reversed_at IS NULL), 0) AS credit_total,
                 COALESCE((SELECT SUM(s.advance_cents) FROM sales s WHERE s.customer_id = c.id), 0)
                   + COALESCE((SELECT SUM(amount_cents) FROM payments p WHERE p.customer_id = c.id), 0) AS paid_total,
                 MAX(0, COALESCE((SELECT SUM(amount_cents) FROM payments p WHERE p.customer_id = c.id), 0)
                   - COALESCE((SELECT SUM(MAX(0, s.total_cents - s.advance_cents - s.cod_cents)) FROM sales s
                               WHERE s.customer_id = c.id AND s.reversed_at IS NULL), 0)) AS advance_balance
               FROM customers c
               WHERE (? = '' OR c.name LIKE ? OR c.phone LIKE ?)
               ORDER BY c.name COLLATE NOCASE ASC""",
            arrayOf(term, like, like),
        ).rows { cursor ->
            val id = cursor.int("id")
            val info = receivables[id]
            cursor.toCustomer().copy(
                creditTotalCents = cursor.long("credit_total"),
                paidCents = cursor.long("paid_total"),
                balanceCents = info?.balance ?: 0,
                advanceBalanceCents = cursor.long("advance_balance"),
                overdueCents = info?.overdue ?: 0,
                oldestDays = info?.oldestDays,
            )
        }
    }

    suspend fun createCustomer(party: NewParty): Customer = write { db ->
        val name = party.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Customer name is required.")
        val values = ContentValues().apply {
            put("name", name)
            put("phone", party.phone.trim().take(40))
            put("address", party.address.trim().take(240))
            put("note", party.note.trim().take(240))
            put("created_at", nowIso())
        }
        val id = db.insertOrThrow("customers", null, values).toInt()
        customerById(db, id) ?: throw StoreException("Could not save the customer.")
    }

    private fun customerById(db: SQLiteDatabase, id: Int): Customer? =
        db.rawQuery("SELECT * FROM customers WHERE id = ?", arrayOf(id.toString())).use { cursor ->
            if (cursor.moveToFirst()) cursor.toCustomer() else null
        }

    suspend fun customerDetail(id: Int): CustomerDetail = read { db ->
        val customer = customerById(db, id) ?: throw StoreException("Customer not found.")
        val sales = db.rawQuery(
            """SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_name
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
               WHERE s.customer_id = ? ORDER BY s.created_at DESC, s.id DESC LIMIT 200""",
            arrayOf(id.toString()),
        ).rows { it.toSale() }
        val items = loadSaleItems(db, sales.map { it.id })
        val payments = db.rawQuery(
            "SELECT * FROM payments WHERE customer_id = ? ORDER BY created_at DESC, id DESC LIMIT 200",
            arrayOf(id.toString()),
        ).rows { it.toPayment() }
        val receivable = loadReceivables(db)[id]

        val active = sales.filter { it.reversedAt == null }
        // An order payment already raised that sale's advance, so it must not be
        // pooled onto the remaining dues a second time.
        val pool = payments.filter { it.saleId.isBlank() }.sumOf { it.amountCents }
        var left = pool
        val outstanding = mutableMapOf<String, Long>()
        active.filter { it.dueCents > 0 }
            .sortedBy { it.createdAt }
            .forEach { sale ->
                val applied = minOf(left, sale.dueCents)
                left -= applied
                outstanding[sale.id] = sale.dueCents - applied
            }

        CustomerDetail(
            customer = customer,
            creditTotalCents = active.sumOf { it.dueCents },
            paidCents = payments.sumOf { it.amountCents } + sales.sumOf { it.advanceCents },
            balanceCents = receivable?.balance ?: 0,
            advanceBalanceCents = maxOf(0, pool - active.sumOf { it.dueCents }),
            overdueCents = receivable?.overdue ?: 0,
            sales = sales.map { it.copy(items = items[it.id].orEmpty(), outstandingCents = outstanding[it.id] ?: 0) },
            payments = payments,
        )
    }

    suspend fun addCustomerPayment(
        id: Int,
        amountCents: Long,
        method: String,
        note: String,
        chargeCents: Long = 0,
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        customerById(db, id) ?: throw StoreException("Customer not found.")
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        val values = ContentValues().apply {
            put("id", nextTransactionId(db, "PIN", "payments"))
            put("customer_id", id)
            put("amount_cents", amountCents)
            put("method", method.trim().take(20).ifBlank { "cash" })
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(160))
            put("created_at", transactionTimestamp(createdAt))
        }
        db.insertOrThrow("payments", null, values)
    }

    /**
     * Records money collected against one order's remaining due. The payment is a
     * normal customer payment (so it shows in the customer's history and the
     * ledger), and the order's advance rises so its due clears.
     */
    suspend fun recordSaleDue(
        saleId: String,
        amountCents: Long,
        method: String = "cash",
        chargeCents: Long = 0,
        note: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        val sale = db.rawQuery("SELECT * FROM sales WHERE id = ?", arrayOf(saleId)).use { cursor ->
            if (cursor.moveToFirst()) cursor.toSale() else null
        } ?: throw StoreException("Order not found.")
        if (sale.isReversed) throw StoreException("A closed order has no due to collect.")
        if (sale.dueCents <= 0) throw StoreException("${sale.orderLabel} has nothing left to collect.")
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        val paid = minOf(amountCents, sale.dueCents)
        var customerId = sale.customerId
        if (customerId == null) {
            customerId = insertCustomer(db, sale.displayName, sale.customerPhone, sale.customerAddress)
            db.execSQL("UPDATE sales SET customer_id = ? WHERE id = ?", arrayOf<Any?>(customerId, saleId))
        }
        val values = ContentValues().apply {
            put("id", nextTransactionId(db, "PIN", "payments"))
            put("customer_id", customerId)
            put("sale_id", saleId)
            put("amount_cents", paid)
            put("method", method.trim().take(20).ifBlank { "cash" })
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", ("For ${sale.orderLabel}" +
                note.trim().takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()).take(160))
            put("created_at", transactionTimestamp(createdAt))
        }
        db.insertOrThrow("payments", null, values)
        db.execSQL(
            "UPDATE sales SET advance_cents = advance_cents + ? WHERE id = ?",
            arrayOf<Any?>(paid, saleId),
        )
        logActivity(db, "payment", "sale", saleId, "Collected ${money(paid)}")
        paid
    }

    suspend fun suppliers(): List<Supplier> = read { db ->
        db.rawQuery(
            """SELECT s.*,
                 COALESCE((SELECT SUM(total_cents) FROM purchases p WHERE p.supplier_id = s.id), 0) AS purchased_total,
                 COALESCE((SELECT SUM(paid_cents) FROM purchases p WHERE p.supplier_id = s.id), 0)
                   + COALESCE((SELECT SUM(amount_cents) FROM supplier_payments sp WHERE sp.supplier_id = s.id), 0) AS paid_total,
                 MAX(0, COALESCE((SELECT SUM(amount_cents) FROM supplier_payments sp WHERE sp.supplier_id = s.id), 0)
                   - COALESCE((SELECT SUM(total_cents - paid_cents) FROM purchases p WHERE p.supplier_id = s.id), 0)) AS advance_balance,
                 COALESCE((SELECT COUNT(*) FROM purchases p WHERE p.supplier_id = s.id), 0) AS purchase_count
               FROM suppliers s ORDER BY s.name COLLATE NOCASE ASC""",
        ).rows { cursor ->
            val purchased = cursor.long("purchased_total")
            val paid = cursor.long("paid_total")
            cursor.toSupplier().copy(
                purchasedCents = purchased,
                paidCents = paid,
                owedCents = maxOf(0, purchased - paid),
                advanceBalanceCents = cursor.long("advance_balance"),
                purchaseCount = cursor.int("purchase_count"),
            )
        }
    }

    suspend fun createSupplier(party: NewParty): Supplier = write { db ->
        val name = party.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Supplier name is required.")
        val values = ContentValues().apply {
            put("name", name)
            put("phone", party.phone.trim().take(40))
            put("address", party.address.trim().take(240))
            put("note", party.note.trim().take(240))
            put("created_at", nowIso())
        }
        val id = db.insertOrThrow("suppliers", null, values).toInt()
        db.rawQuery("SELECT * FROM suppliers WHERE id = ?", arrayOf(id.toString())).use { cursor ->
            if (cursor.moveToFirst()) cursor.toSupplier() else throw StoreException("Could not save the supplier.")
        }
    }

    suspend fun addSupplierPayment(
        id: Int,
        amountCents: Long,
        method: String,
        note: String,
        chargeCents: Long = 0,
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        val exists = db.rawQuery("SELECT id FROM suppliers WHERE id = ?", arrayOf(id.toString()))
            .use { cursor -> cursor.moveToFirst() }
        if (!exists) throw StoreException("Supplier not found.")
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        val values = ContentValues().apply {
            put("id", nextTransactionId(db, "POU", "supplier_payments"))
            put("supplier_id", id)
            put("amount_cents", amountCents)
            put("method", method.trim().take(20).ifBlank { "cash" })
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(160))
            put("created_at", transactionTimestamp(createdAt))
        }
        db.insertOrThrow("supplier_payments", null, values)
    }

    private fun supplierOwed(db: SQLiteDatabase, id: Int): Long? =
        db.rawQuery(
            """SELECT (SELECT COALESCE(SUM(total_cents), 0) FROM purchases WHERE supplier_id = ?)
                    - (SELECT COALESCE(SUM(paid_cents), 0) FROM purchases WHERE supplier_id = ?)
                    - (SELECT COALESCE(SUM(amount_cents), 0) FROM supplier_payments WHERE supplier_id = ?) AS owed""",
            arrayOf(id.toString(), id.toString(), id.toString()),
        ).use { cursor -> if (cursor.moveToFirst()) maxOf(0, cursor.getLong(0)) else null }

    suspend fun customerByPhone(phone: String): Customer? = read { db ->
        val digits = phone.filter { it.isDigit() }
        if (digits.length < 3) return@read null
        db.rawQuery("SELECT * FROM customers ORDER BY id DESC LIMIT 1000", null).rows { it.toCustomer() }
            .firstOrNull { customer -> customer.phone.filter { it.isDigit() } == digits }
    }

    suspend fun updateCustomer(id: Int, party: NewParty) = write { db ->
        val name = party.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Customer name is required.")
        val values = ContentValues().apply {
            put("name", name)
            put("phone", party.phone.trim().take(40))
            put("address", party.address.trim().take(240))
            put("note", party.note.trim().take(240))
        }
        val updated = db.update("customers", values, "id = ?", arrayOf(id.toString()))
        if (updated == 0) throw StoreException("Customer not found.")
    }

    suspend fun deleteCustomer(id: Int) = write { db ->
        val orders = countOf(db, "SELECT COUNT(*) FROM sales WHERE customer_id = ?", id)
        if (orders > 0) {
            throw StoreException("This customer has $orders orders, so they cannot be deleted.")
        }
        db.delete("payments", "customer_id = ?", arrayOf(id.toString()))
        db.delete("customers", "id = ?", arrayOf(id.toString()))
    }

    suspend fun updateSupplier(id: Int, party: NewParty) = write { db ->
        val name = party.name.trim().take(120)
        if (name.isEmpty()) throw StoreException("Supplier name is required.")
        val values = ContentValues().apply {
            put("name", name)
            put("phone", party.phone.trim().take(40))
            put("address", party.address.trim().take(240))
            put("note", party.note.trim().take(240))
        }
        val updated = db.update("suppliers", values, "id = ?", arrayOf(id.toString()))
        if (updated == 0) throw StoreException("Supplier not found.")
    }

    suspend fun deleteSupplier(id: Int) = write { db ->
        val purchases = countOf(db, "SELECT COUNT(*) FROM purchases WHERE supplier_id = ?", id)
        if (purchases > 0) {
            throw StoreException("This supplier has $purchases purchases, so they cannot be deleted.")
        }
        db.delete("supplier_payments", "supplier_id = ?", arrayOf(id.toString()))
        db.delete("suppliers", "id = ?", arrayOf(id.toString()))
    }

    private fun countOf(db: SQLiteDatabase, sql: String, id: Int): Int =
        db.rawQuery(sql, arrayOf(id.toString())).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    /* ----------------------------------------------------------------- sales */

    suspend fun sales(
        query: String = "",
        delivery: String = "",
        range: SalesRange = SalesRange.ALL,
        limit: Int = 200,
        status: com.gammaerp.android.domain.SaleStatusFilter = com.gammaerp.android.domain.SaleStatusFilter.ALL,
        account: String = "",
        channel: String = "",
    ): SalesPage = read { db ->
        val days = when (range) {
            SalesRange.ALL -> 0
            SalesRange.TODAY -> 1
            SalesRange.LAST_7 -> 7
            SalesRange.LAST_30 -> 30
        }
        val conditions = mutableListOf<String>()
        val args = mutableListOf<String>()
        val term = query.trim()
        if (term.isNotEmpty()) {
            val like = "%$term%"
            val digits = term.filter { it.isDigit() }
            val orderClause = if (digits.isNotEmpty()) " OR s.order_no = ?" else ""
            conditions += "(s.customer_name LIKE ? OR s.customer_phone LIKE ? OR c.name LIKE ?$orderClause" +
                " OR s.id IN (SELECT si.sale_id FROM sale_items si WHERE si.name LIKE ?))"
            args += like
            args += like
            args += like
            if (digits.isNotEmpty()) args += (digits.toIntOrNull() ?: -1).toString()
            args += like
        }
        if (delivery.isNotBlank()) {
            conditions += "s.delivery_method = ?"
            args += delivery
        }
        if (days > 0) {
            conditions += "s.created_at >= ?"
            args += isoAt(startOfShopDay(nowMs()) - (days - 1) * DAY_MS)
        }
        // Status runs in SQL: narrowing only the newest page in memory made
        // older matching orders vanish from the list.
        when (status) {
            com.gammaerp.android.domain.SaleStatusFilter.ALL -> Unit
            com.gammaerp.android.domain.SaleStatusFilter.ACTIVE -> conditions += "s.reversed_at IS NULL"
            com.gammaerp.android.domain.SaleStatusFilter.REVERSED -> conditions += "s.reversed_at IS NOT NULL"
            com.gammaerp.android.domain.SaleStatusFilter.PENDING -> {
                conditions += "s.reversed_at IS NULL AND s.delivery_status = ?"
                args += "PENDING"
            }
            com.gammaerp.android.domain.SaleStatusFilter.PAID -> {
                conditions += "s.reversed_at IS NULL AND s.delivery_status = ?"
                args += "PAID"
            }
            com.gammaerp.android.domain.SaleStatusFilter.IN_TRANSIT -> {
                conditions += "s.reversed_at IS NULL AND s.delivery_status = ?"
                args += "IN_TRANSIT"
            }
            com.gammaerp.android.domain.SaleStatusFilter.DELIVERED -> {
                conditions += "s.reversed_at IS NULL AND s.delivery_status = ?"
                args += "DELIVERED"
            }
            com.gammaerp.android.domain.SaleStatusFilter.ON_HOLD -> {
                conditions += "s.reversed_at IS NULL AND s.delivery_status = ?"
                args += "HOLD"
            }
            com.gammaerp.android.domain.SaleStatusFilter.RETURNED -> {
                conditions += "s.delivery_status = ?"
                args += "RETURNED"
            }
            com.gammaerp.android.domain.SaleStatusFilter.CANCELLED -> {
                conditions += "s.delivery_status = ?"
                args += "CANCELLED"
            }
        }
        if (account.isNotBlank()) {
            conditions += "s.account_name = ? COLLATE NOCASE"
            args += account
        }
        if (channel.isNotBlank()) {
            conditions += "s.channel_name = ? COLLATE NOCASE"
            args += channel
        }
        val where = if (conditions.isEmpty()) "" else "WHERE ${conditions.joinToString(" AND ")}"
        val summary = db.rawQuery(
            """SELECT COUNT(*) AS n,
                      COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN 1 ELSE 0 END), 0) AS active,
                      COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN s.total_cents ELSE 0 END), 0) AS total,
                      COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN s.cod_cents ELSE 0 END), 0) AS cod,
                      COALESCE(SUM(CASE WHEN s.reversed_at IS NULL
                                        THEN MAX(0, s.total_cents - s.advance_cents - s.cod_cents) ELSE 0 END), 0) AS due
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id $where""",
            args.toTypedArray(),
        ).use { cursor ->
            cursor.moveToFirst()
            SalesSummary(
                count = cursor.getInt(1),
                reversedCount = cursor.getInt(0) - cursor.getInt(1),
                totalCents = cursor.getLong(2),
                codCents = cursor.getLong(3),
                dueCents = cursor.getLong(4),
            )
        }
        val sales = db.rawQuery(
            """SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_name
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
               $where ORDER BY s.created_at DESC, s.id DESC LIMIT ?""",
            (args + minOf(200, maxOf(1, limit)).toString()).toTypedArray(),
        ).rows { it.toSale() }
        val items = loadSaleItems(db, sales.map { it.id })
        SalesPage(
            sales = sales.map { it.copy(items = items[it.id].orEmpty()) },
            summary = summary,
        )
    }

    suspend fun createSale(
        items: List<Pair<Int, Int>>,
        variantIds: List<Int?> = emptyList(),
        deliveryMethod: String,
        discountCents: Long,
        advanceCents: Long,
        codCents: Long,
        note: String,
        customerId: Int?,
        newCustomer: NewParty?,
        chargeCents: Long = 0,
        deliveryChargeCents: Long = 0,
        /** The courier's tracking number, shown on the order, its detail and its payout. */
        trackingId: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ): Sale = write { db ->
        if (items.isEmpty()) throw StoreException("Add at least one product to the sale.")
        val merged = LinkedHashMap<Pair<Int, Int?>, Int>()
        items.forEachIndexed { index, (productId, qty) ->
            val variantId = variantIds.getOrNull(index)
            val key = productId to variantId
            merged[key] = (merged[key] ?: 0) + qty
        }
        val lines = mutableListOf<SaleLineDraft>()
        for ((key, qty) in merged) {
            val (productId, variantId) = key
            val product = productById(db, productId)
                ?: throw StoreException("One of the products is no longer available.")
            if (!product.active) throw StoreException("${product.name} is no longer available.")
            if (qty <= 0) throw StoreException("Enter a quantity for ${product.name}.")
            val variants = loadVariants(db, productId)
            val variant = variantId?.let { id -> variants.firstOrNull { it.id == id } }
            if (variants.isNotEmpty() && variant == null) throw StoreException("Choose a variant for ${product.name}.")
            if (variant != null && qty > variant.stock) throw StoreException("${product.name} · ${variant.label}: only ${variant.stock} in stock.")
            if (variant == null && qty > product.stock) throw StoreException("${product.name}: only ${product.stock} in stock.")
            lines += SaleLineDraft(product, variant?.id, variant?.label.orEmpty(), qty, product.priceCents * qty)
        }

        val subtotal = lines.sumOf { it.lineTotal }
        val discount = minOf(maxOf(0, discountCents), subtotal)
        val charge = maxOf(0, chargeCents)
        val deliveryCharge = maxOf(0, deliveryChargeCents)
        val total = subtotal - discount + charge + deliveryCharge
        val cost = lines.sumOf { it.product.costCents * it.qty }
        val orderNo = nextOrderNo(db)
        val advance = minOf(total, maxOf(0, advanceCents))
        // COD may be more than what is still unpaid: a courier often collects a
        // round figure, or cash on top of the goods. Nothing is refunded here, so
        // the order is simply settled with no due.
        val cod = maxOf(0, codCents)
        val due = maxOf(0, total - advance - cod)
        val now = transactionTimestamp(createdAt)

        var resolvedCustomerId = customerId
        var snapshot = Triple("", "", "")
        if (resolvedCustomerId != null) {
            val existing = customerById(db, resolvedCustomerId)
            if (existing != null) {
                val edited = newCustomer
                snapshot = Triple(
                    edited?.name?.trim()?.takeIf { it.isNotBlank() } ?: existing.name,
                    edited?.phone?.trim()?.takeIf { it.isNotBlank() } ?: existing.phone,
                    edited?.address?.trim()?.takeIf { it.isNotBlank() } ?: existing.address,
                )
                if (snapshot != Triple(existing.name, existing.phone, existing.address)) {
                    db.execSQL(
                        "UPDATE customers SET name = ?, phone = ?, address = ? WHERE id = ?",
                        arrayOf<Any?>(snapshot.first, snapshot.second, snapshot.third, existing.id),
                    )
                }
            } else {
                resolvedCustomerId = null
            }
        }
        if (resolvedCustomerId == null && !newCustomer?.name.isNullOrBlank()) {
            val created = insertCustomer(
                db,
                newCustomer?.name.orEmpty(),
                newCustomer?.phone.orEmpty(),
                newCustomer?.address.orEmpty(),
            )
            resolvedCustomerId = created
            snapshot = Triple(
                newCustomer?.name.orEmpty().trim().take(120),
                newCustomer?.phone.orEmpty().trim().take(40),
                newCustomer?.address.orEmpty().trim().take(240),
            )
        }
        if (snapshot.first.isBlank()) {
            // Name the walk-in after the phone they gave us, so the record stays findable.
            val fallback = newCustomer?.phone.orEmpty().trim().take(40)
                .ifBlank { "CUS-" + orderNo.toString().padStart(2, '0') }
            snapshot = Triple(
                fallback,
                newCustomer?.phone.orEmpty().trim().take(40),
                newCustomer?.address.orEmpty().trim().take(240),
            )
        }
        // A typed name or phone is a real customer even when the order is paid in full.
        val detailsGiven = !newCustomer?.name.isNullOrBlank() || !newCustomer?.phone.isNullOrBlank()
        if (resolvedCustomerId == null && (due > 0 || detailsGiven)) {
            resolvedCustomerId = insertCustomer(db, snapshot.first, snapshot.second, snapshot.third)
        }

        val saleId = orderLabel(orderNo, orderPrefix) + deviceSuffix(db)
        val deliveryGroup = deliveryGroupFor(db, deliveryMethod)
        val paymentMethod = when {
            due > 0 -> "credit"
            advance >= total -> "cash"
            else -> "cod"
        }
        val saleValues = ContentValues().apply {
            put("id", saleId)
            put("created_at", now)
            put("order_no", orderNo)
            if (resolvedCustomerId == null) putNull("customer_id") else put("customer_id", resolvedCustomerId)
            put("customer_name", snapshot.first)
            put("customer_phone", snapshot.second)
            put("customer_address", snapshot.third)
            put("delivery_method", deliveryMethod.trim().take(40))
            put("delivery_group", deliveryGroup)
            put("payment_method", paymentMethod)
            put("subtotal_cents", subtotal)
            put("discount_cents", discount)
            put("delivery_charge_cents", deliveryCharge)
            put("charge_cents", charge)
            put("total_cents", total)
            putFlow(flow)
            put("advance_cents", advance)
            put("cod_cents", cod)
            put("cost_cents", cost)
            put("tracking_id", trackingId.trim().take(60))
            // Nothing left to collect: the order starts out as Paid.
            put("delivery_status", if (due == 0L && cod == 0L) "PAID" else "PENDING")
            put("note", note.trim().take(240))
        }
        db.insertOrThrow("sales", null, saleValues)
        logActivity(db, "created", "sale", saleId, "Total ${money(total)}")

        val mapped = mutableListOf<SaleItem>()
        lines.forEach { line ->
            val product = line.product
            val qty = line.qty
            val lineTotal = line.lineTotal
            val itemValues = ContentValues().apply {
                put("sale_id", saleId)
                put("product_id", product.id)
                if (line.variantId == null) putNull("variant_id") else put("variant_id", line.variantId)
                put("variant_label", line.variantLabel)
                put("name", product.name)
                put("qty", qty)
                put("unit_price_cents", product.priceCents)
                put("unit_cost_cents", product.costCents)
                put("line_total_cents", lineTotal)
            }
            db.insertOrThrow("sale_items", null, itemValues)
            if (line.variantId != null) db.execSQL("UPDATE product_variants SET stock = stock - ? WHERE id = ?", arrayOf<Any?>(qty, line.variantId))
            db.execSQL(
                "UPDATE products SET stock = stock - ? WHERE id = ?",
                arrayOf<Any?>(qty, product.id),
            )
            movement(
                db = db,
                productId = product.id,
                delta = -qty,
                reason = "sale",
                unitCostCents = null,
                supplier = "",
                note = "Sale ${orderLabel(orderNo, orderPrefix)}${line.variantLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}",
                now = now,
            )
            mapped += SaleItem(
                productId = product.id,
                variantId = line.variantId,
                variantLabel = line.variantLabel,
                name = product.name,
                qty = qty,
                unitPriceCents = product.priceCents,
                unitCostCents = product.costCents,
                lineTotalCents = lineTotal,
            )
        }

        Sale(
            id = saleId,
            orderNo = orderNo,
            orderLabel = orderLabel(orderNo, orderPrefix),
            createdAt = now,
            customerId = resolvedCustomerId,
            customerName = snapshot.first.ifBlank { null },
            customerPhone = snapshot.second,
            customerAddress = snapshot.third,
            deliveryMethod = deliveryMethod.trim().take(40),
            deliveryGroup = deliveryGroup,
            paymentMethod = paymentMethod,
            accountId = flow.accountId,
            accountName = flow.accountName,
            channelName = flow.channelName,
            subtotalCents = subtotal,
            discountCents = discount,
            deliveryChargeCents = deliveryCharge,
            chargeCents = charge,
            totalCents = total,
            advanceCents = advance,
            codCents = cod,
            dueCents = due,
            costCents = cost,
            note = note.trim().take(240),
            trackingId = trackingId.trim().take(60),
            items = mapped,
        )
    }

    private fun insertCustomer(db: SQLiteDatabase, name: String, phone: String, address: String): Int {
        val values = ContentValues().apply {
            put("name", name.trim().take(120))
            put("phone", phone.trim().take(40))
            put("address", address.trim().take(240))
            put("note", "")
            put("created_at", nowIso())
        }
        return db.insertOrThrow("customers", null, values).toInt()
    }

    suspend fun reverseSale(
        id: String,
        kind: String,
        note: String,
        /** What the shop paid the courier to bring this parcel back, 0 if nothing. */
        returnChargeCents: Long = 0,
        flow: MoneyFlow = MoneyFlow(),
    ) = write { db ->
        val sale = db.rawQuery(
            "SELECT * FROM sales WHERE id = ?",
            arrayOf(id),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toSale() else null }
            ?: throw StoreException("Sale not found.")
        if (sale.reversedAt != null) {
            throw StoreException("${sale.orderLabel} was already ${sale.reversalKind.ifBlank { "reversed" }}.")
        }
        if (sale.payoutId != null) {
            throw StoreException("${sale.orderLabel} is already settled in a courier payout. Void the payout first, then reverse the order.")
        }
        val reversalKind = if (kind.trim() == "returned") "returned" else "void"
        val now = nowIso()
        val values = ContentValues().apply {
            put("reversed_at", now)
            put("reversal_kind", reversalKind)
            put("reversal_note", note.trim().take(160))
            put("delivery_status", if (reversalKind == "returned") "RETURNED" else "CANCELLED")
        }
        db.update("sales", values, "id = ?", arrayOf(id))
        logActivity(db, reversalKind, "sale", id, note.trim())
        val items = db.rawQuery(
            "SELECT * FROM sale_items WHERE sale_id = ?",
            arrayOf(id),
        ).rows { it.toSaleItem() }
        items.forEach { item ->
            val productId = item.productId ?: return@forEach
            item.variantId?.let { variantId ->
                db.execSQL("UPDATE product_variants SET stock = stock + ? WHERE id = ?", arrayOf<Any?>(item.qty, variantId))
            }
            db.execSQL(
                "UPDATE products SET stock = stock + ? WHERE id = ?",
                arrayOf<Any?>(item.qty, productId),
            )
            movement(
                db = db,
                productId = productId,
                delta = item.qty,
                reason = if (reversalKind == "returned") "return" else "void",
                unitCostCents = null,
                supplier = "",
                note = "${if (reversalKind == "returned") "Returned" else "Voided"} ${sale.orderLabel}",
                now = now,
            )
        }
        // A return sometimes costs the shop the courier charge; the customer
        // pays it the rest of the time, in which case nothing is recorded.
        if (reversalKind == "returned" && returnChargeCents > 0) {
            val returnCost = ContentValues().apply {
                put("id", nextTransactionId(db, "EXP", "expenses"))
                put("created_at", now)
                put("category", RETURN_COURIER_CATEGORY)
                put("amount_cents", returnChargeCents)
                put("discount_cents", 0)
                put("charge_cents", 0)
                putFlow(flow)
                put(
                    "note",
                    "Return charge for ${sale.orderLabel}" +
                        sale.deliveryMethod.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() +
                        note.trim().takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                )
            }
            db.insertOrThrow("expenses", null, returnCost)
        }
    }

    suspend fun setSaleDeliveryStatus(id: String, status: DeliveryStatus) = write { db ->
        val sale = db.rawQuery("SELECT * FROM sales WHERE id = ?", arrayOf(id)).use { c -> if (c.moveToFirst()) c.toSale() else null }
            ?: throw StoreException("Order not found.")
        if (sale.isReversed) throw StoreException("This order is already closed as ${sale.deliveryStatus.label.lowercase()}.")
        if (status == DeliveryStatus.RETURNED || status == DeliveryStatus.CANCELLED) {
            if (sale.payoutId != null) throw StoreException("This order is already paid out; its status cannot be changed to ${status.label.lowercase()}.")
            throw StoreException("Use the return or cancel action so stock is restored safely.")
        }
        if (status == sale.deliveryStatus) return@write
        if (status == DeliveryStatus.PAID && sale.isCourierDelivery) {
            throw StoreException(
                "${sale.orderLabel} goes out with ${sale.deliveryMethod}. Record the courier payout to mark it paid — " +
                    "that is the only way courier cash is confirmed.",
            )
        }
        if (sale.payoutId != null) {
            throw StoreException("${sale.orderLabel} is already paid out, so its status is final.")
        }
        if (status !in sale.nextStatuses) {
            val next = sale.nextStatuses.joinToString(", ") { it.label }.ifBlank { "nothing" }
            throw StoreException(
                "${sale.orderLabel} is ${sale.deliveryStatus.label.lowercase()}; from here you can set $next.",
            )
        }
        db.execSQL("UPDATE sales SET delivery_status = ? WHERE id = ?", arrayOf<Any?>(status.name, id))
        logActivity(db, "status", "sale", id, status.label)
    }

    suspend fun updateSaleInfo(id: String, customerName: String, phone: String, address: String, deliveryMethod: String, note: String, createdAt: String, trackingId: String = "") = write { db ->
        val sale = db.rawQuery("SELECT * FROM sales WHERE id = ?", arrayOf(id)).use { c -> if (c.moveToFirst()) c.toSale() else null }
            ?: throw StoreException("Order not found.")
        if (sale.isReversed) throw StoreException("A closed order cannot be edited.")
        if (sale.payoutId != null) throw StoreException("This order is already paid out and cannot be edited.")
        val values = ContentValues().apply {
            put("customer_name", customerName.trim().take(120)); put("customer_phone", phone.trim().take(40))
            put("customer_address", address.trim().take(240)); put("delivery_method", deliveryMethod.trim().take(40))
            put("delivery_group", deliveryGroupFor(db, deliveryMethod))
            put("tracking_id", trackingId.trim().take(60))
            put("note", note.trim().take(240)); put("created_at", transactionTimestamp(createdAt))
        }
        db.update("sales", values, "id = ?", arrayOf(id))
    }

    suspend fun updateSale(
        id: String, lines: List<SaleEditLine>, customerName: String, phone: String, address: String,
        deliveryMethod: String, discountCents: Long, deliveryChargeCents: Long, advanceCents: Long,
        codCents: Long, note: String, createdAt: String, trackingId: String = "",
    ) = write { db ->
        val sale = db.rawQuery("SELECT * FROM sales WHERE id = ?", arrayOf(id)).use { c -> if (c.moveToFirst()) c.toSale() else null }
            ?: throw StoreException("Order not found.")
        if (sale.isReversed || sale.payoutId != null) throw StoreException("This order is closed or paid out and cannot be edited.")
        if (lines.isEmpty()) throw StoreException("Keep at least one order item. Use Delete order to remove it.")
        val oldItems = db.rawQuery("SELECT * FROM sale_items WHERE sale_id = ?", arrayOf(id)).rows { it.toSaleItem() }
        val oldQtyProduct = oldItems.filter { it.productId != null }.groupBy { it.productId!! }.mapValues { (_, v) -> v.sumOf { it.qty } }
        val oldQtyVariant = oldItems.filter { it.variantId != null }.groupBy { it.variantId!! }.mapValues { (_, v) -> v.sumOf { it.qty } }
        val merged = LinkedHashMap<Pair<Int, Int?>, Int>()
        lines.forEach { line -> if (line.qty > 0) merged[line.productId to line.variantId] = (merged[line.productId to line.variantId] ?: 0) + line.qty }
        if (merged.isEmpty()) throw StoreException("Enter a quantity for at least one item.")
        val drafts = mutableListOf<SaleLineDraft>()
        for ((key, qty) in merged) {
            val (productId, variantId) = key
            val product = productById(db, productId) ?: throw StoreException("One of the products no longer exists.")
            val variants = loadVariants(db, productId)
            val variant = variantId?.let { v -> variants.firstOrNull { it.id == v } }
            if (variants.isNotEmpty() && variant == null) throw StoreException("Choose a valid variant for ${product.name}.")
            if (variant != null) {
                val available = variant.stock + (oldQtyVariant[variant.id] ?: 0)
                if (qty > available) throw StoreException("${product.name} · ${variant.label}: only $available units are available for this order.")
            } else {
                val available = product.stock + (oldQtyProduct[productId] ?: 0)
                if (qty > available) throw StoreException("${product.name}: only $available units are available for this order.")
            }
            val inputLine = lines.first { it.productId == productId && it.variantId == variantId }
            val unitPrice = inputLine.unitPriceCents ?: product.priceCents
            val unitCost = inputLine.unitCostCents ?: product.costCents
            drafts += SaleLineDraft(product, variant?.id, variant?.label.orEmpty(), qty, unitPrice * qty, unitCost)
        }
        val oldQtyAll = oldQtyProduct
        val newQtyAll = drafts.groupBy { it.product.id }.mapValues { (_, v) -> v.sumOf { it.qty } }
        (oldQtyAll.keys + newQtyAll.keys).forEach { productId ->
            val delta = (oldQtyAll[productId] ?: 0) - (newQtyAll[productId] ?: 0)
            if (delta != 0) {
                db.execSQL("UPDATE products SET stock = stock + ? WHERE id = ?", arrayOf<Any?>(delta, productId))
                movement(db, productId, delta, "sale_edit", null, "", "Updated ${sale.orderLabel}", nowIso())
            }
        }
        val newQtyVariant = drafts.filter { it.variantId != null }.groupBy { it.variantId!! }.mapValues { (_, v) -> v.sumOf { it.qty } }
        (oldQtyVariant.keys + newQtyVariant.keys).forEach { variantId ->
            val delta = (oldQtyVariant[variantId] ?: 0) - (newQtyVariant[variantId] ?: 0)
            if (delta != 0) db.execSQL("UPDATE product_variants SET stock = stock + ? WHERE id = ?", arrayOf<Any?>(delta, variantId))
        }
        db.delete("sale_items", "sale_id = ?", arrayOf(id))
        drafts.forEach { line ->
            val item = ContentValues().apply {
                put("sale_id", id); put("product_id", line.product.id)
                if (line.variantId == null) putNull("variant_id") else put("variant_id", line.variantId)
                put("variant_label", line.variantLabel); put("name", line.product.name); put("qty", line.qty)
                put("unit_price_cents", if (line.qty == 0) 0 else line.lineTotal / line.qty); put("unit_cost_cents", line.unitCostCents); put("line_total_cents", line.lineTotal)
            }
            db.insertOrThrow("sale_items", null, item)
        }
        val subtotal = drafts.sumOf { it.lineTotal }
        val discount = discountCents.coerceIn(0, subtotal)
        val delivery = maxOf(0, deliveryChargeCents)
        // The extra charge is not editable here, so it simply carries over.
        val extra = maxOf(0, sale.extraChargeCents)
        val total = subtotal - discount + maxOf(0, sale.chargeCents) + delivery + extra
        val advance = advanceCents.coerceIn(0, total)
        // COD is allowed above the unpaid part; the excess is simply settled cash.
        val cod = maxOf(0, codCents)
        val due = maxOf(0, total - advance - cod)
        val values = ContentValues().apply {
            put("customer_name", customerName.trim().take(120)); put("customer_phone", phone.trim().take(40)); put("customer_address", address.trim().take(240))
            put("delivery_method", deliveryMethod.trim().take(40)); put("delivery_group", deliveryGroupFor(db, deliveryMethod))
            put("discount_cents", discount); put("delivery_charge_cents", delivery)
            put("subtotal_cents", subtotal)
            put("total_cents", total); put("advance_cents", advance); put("cod_cents", cod); put("cost_cents", drafts.sumOf { it.unitCostCents * it.qty })
            put("tracking_id", trackingId.trim().take(60))
            put("payment_method", if (due > 0) "credit" else if (cod > 0) "cod" else "cash")
            put("note", note.trim().take(240)); put("created_at", transactionTimestamp(createdAt))
        }
        db.update("sales", values, "id = ?", arrayOf(id))
    }

    private fun loadSaleItems(db: SQLiteDatabase, saleIds: List<String>): Map<String, List<SaleItem>> {
        if (saleIds.isEmpty()) return emptyMap()
        val placeholders = saleIds.joinToString(",") { "?" }
        val result = mutableMapOf<String, MutableList<SaleItem>>()
        db.rawQuery(
            "SELECT * FROM sale_items WHERE sale_id IN ($placeholders) ORDER BY id ASC",
            saleIds.toTypedArray(),
        ).rows { cursor ->
            val saleId = cursor.text("sale_id")
            result.getOrPut(saleId) { mutableListOf() } += cursor.toSaleItem()
        }
        return result
    }

    /* ------------------------------------------------------------- purchases */

    suspend fun purchases(limit: Int = 100): PurchasesPage = read { db ->
        val all = db.rawQuery(
            "SELECT id, supplier_id, total_cents, paid_cents, created_at FROM purchases ORDER BY created_at ASC, id ASC",
        ).rows { cursor ->
            PurchaseDueRow(
                id = cursor.text("id"),
                supplierId = cursor.intOrNull("supplier_id"),
                totalCents = cursor.long("total_cents"),
                paidCents = cursor.long("paid_cents"),
            )
        }
        val paidBySupplier = db.rawQuery(
            "SELECT supplier_id, SUM(amount_cents) AS total FROM supplier_payments GROUP BY supplier_id",
        ).rows { cursor -> cursor.int("supplier_id") to cursor.long("total") }.toMap()
        val pools = paidBySupplier.toMutableMap()
        val outstanding = mutableMapOf<String, Long>()
        all.forEach { purchase ->
            val due = maxOf(0, purchase.totalCents - purchase.paidCents)
            val pool = purchase.supplierId?.let { pools[it] ?: 0 } ?: 0
            val applied = minOf(pool, due)
            if (purchase.supplierId != null && applied > 0) {
                pools[purchase.supplierId] = pool - applied
            }
            outstanding[purchase.id] = due - applied
        }

        val totals = db.rawQuery(
            "SELECT COUNT(*) AS n, COALESCE(SUM(total_cents), 0) AS total FROM purchases",
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0) to cursor.getLong(1)
        }

        val rows = db.rawQuery(
            "SELECT * FROM purchases ORDER BY created_at DESC, id DESC LIMIT ?",
            arrayOf(minOf(200, maxOf(1, limit)).toString()),
        ).rows { it.toPurchase() }
        val items = loadPurchaseItems(db, rows.map { it.id })
        PurchasesPage(
            purchases = rows.map {
                it.copy(
                    dueCents = outstanding[it.id] ?: 0,
                    items = items[it.id].orEmpty(),
                )
            },
            totalCents = totals.second,
            dueCents = outstanding.values.sum(),
            count = totals.first,
        )
    }

    suspend fun createPurchase(
        items: List<PurchaseLineInput>,
        paidCents: Long,
        note: String,
        supplierId: Int?,
        newSupplier: NewParty?,
        discountCents: Long = 0,
        chargeCents: Long = 0,
        /** File name of the payment proof the owner attached, if any. */
        proofPath: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ): Purchase = write { db ->
        if (items.isEmpty()) throw StoreException("Add at least one product to the purchase.")
        val merged = LinkedHashMap<Int, PurchaseLineInput>()
        items.forEach { line ->
            val existing = merged[line.productId]
            merged[line.productId] = if (existing == null) {
                line
            } else {
                existing.copy(qty = existing.qty + line.qty)
            }
        }
        val lines = merged.values.map { line ->
            val product = productById(db, line.productId)
                ?: throw StoreException("One of the products no longer exists.")
            if (line.qty <= 0) throw StoreException("Enter a quantity for ${product.name}.")
            Triple(product, line.qty, maxOf(0, line.unitCostCents))
        }
        val subtotal = lines.sumOf { (_, qty, unitCost) -> qty * unitCost }
        val discount = minOf(maxOf(0, discountCents), subtotal)
        val charge = maxOf(0, chargeCents)
        val total = subtotal - discount + charge
        val paid = minOf(maxOf(0, paidCents), total)

        var resolvedSupplierId = supplierId
        var supplierName = ""
        if (resolvedSupplierId != null) {
            val row = db.rawQuery(
                "SELECT name FROM suppliers WHERE id = ?",
                arrayOf(resolvedSupplierId.toString()),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            if (row != null) supplierName = row else resolvedSupplierId = null
        }
        if (resolvedSupplierId == null && !newSupplier?.name.isNullOrBlank()) {
            val values = ContentValues().apply {
                put("name", newSupplier?.name.orEmpty().trim().take(120))
                put("phone", newSupplier?.phone.orEmpty().trim().take(40))
                put("address", newSupplier?.address.orEmpty().trim().take(240))
                put("note", "")
                put("created_at", nowIso())
            }
            resolvedSupplierId = db.insertOrThrow("suppliers", null, values).toInt()
            supplierName = newSupplier?.name.orEmpty().trim().take(120)
        }

        val purchaseId = nextTransactionId(db, "PUR", "purchases")
        val now = transactionTimestamp(createdAt)
        val purchaseValues = ContentValues().apply {
            put("id", purchaseId)
            put("created_at", now)
            if (resolvedSupplierId == null) putNull("supplier_id") else put("supplier_id", resolvedSupplierId)
            put("supplier_name", supplierName)
            put("total_cents", total)
            put("paid_cents", paid)
            put("discount_cents", discount)
            put("charge_cents", charge)
            putFlow(flow)
            put("note", note.trim().take(240))
            put("proof_path", proofPath.trim().take(200))
        }
        db.insertOrThrow("purchases", null, purchaseValues)

        val mapped = mutableListOf<PurchaseItem>()
        lines.forEach { (product, qty, unitCost) ->
            val itemValues = ContentValues().apply {
                put("purchase_id", purchaseId)
                put("product_id", product.id)
                put("name", product.name)
                put("qty", qty)
                put("unit_cost_cents", unitCost)
                put("line_total_cents", qty * unitCost)
            }
            db.insertOrThrow("purchase_items", null, itemValues)
            if (unitCost > 0) {
                db.execSQL(
                    "UPDATE products SET stock = stock + ?, cost_cents = ? WHERE id = ?",
                    arrayOf<Any?>(qty, unitCost, product.id),
                )
            } else {
                db.execSQL(
                    "UPDATE products SET stock = stock + ? WHERE id = ?",
                    arrayOf<Any?>(qty, product.id),
                )
            }
            movement(
                db = db,
                productId = product.id,
                delta = qty,
                reason = "purchase",
                unitCostCents = unitCost,
                supplier = supplierName,
                note = "Purchase from ${supplierName.ifBlank { "supplier" }}",
                now = now,
            )
            mapped += PurchaseItem(
                productId = product.id,
                name = product.name,
                qty = qty,
                unitCostCents = unitCost,
                lineTotalCents = qty * unitCost,
            )
        }

        Purchase(
            id = purchaseId,
            createdAt = now,
            supplierId = resolvedSupplierId,
            supplierName = supplierName,
            totalCents = total,
            paidCents = paid,
            dueCents = maxOf(0, total - paid),
            discountCents = discount,
            chargeCents = charge,
            accountName = flow.accountName,
            channelName = flow.channelName,
            note = note.trim().take(240),
            proofPath = proofPath.trim().take(200),
            items = mapped,
        )
    }

    private fun loadPurchaseItems(db: SQLiteDatabase, ids: List<String>): Map<String, List<PurchaseItem>> {
        if (ids.isEmpty()) return emptyMap()
        val placeholders = ids.joinToString(",") { "?" }
        val result = mutableMapOf<String, MutableList<PurchaseItem>>()
        db.rawQuery(
            "SELECT * FROM purchase_items WHERE purchase_id IN ($placeholders) ORDER BY id ASC",
            ids.toTypedArray(),
        ).rows { cursor ->
            val id = cursor.text("purchase_id")
            result.getOrPut(id) { mutableListOf() } += cursor.toPurchaseItem()
        }
        return result
    }

    private data class PurchaseDueRow(
        val id: String,
        val supplierId: Int?,
        val totalCents: Long,
        val paidCents: Long,
    )

    /* -------------------------------------------------------------- expenses */

    suspend fun expenses(limit: Int = 150): ExpensePage = read { db ->
        val totals = db.rawQuery(
            "SELECT COUNT(*) AS n, COALESCE(SUM(amount_cents - discount_cents + charge_cents), 0) AS total " +
                "FROM expenses",
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0) to cursor.getLong(1)
        }
        val rows = db.rawQuery(
            "SELECT * FROM expenses ORDER BY created_at DESC, id DESC LIMIT ?",
            arrayOf(minOf(300, maxOf(1, limit)).toString()),
        ).rows { it.toExpense() }
        ExpensePage(expenses = rows, totalCents = totals.second, count = totals.first)
    }

    suspend fun createExpense(
        category: String,
        amountCents: Long,
        note: String,
        discountCents: Long = 0,
        chargeCents: Long = 0,
        /** File name of the payment proof the owner attached, if any. */
        proofPath: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        val cleanCategory = category.trim().take(40)
        if (cleanCategory.isEmpty()) throw StoreException("Choose an expense category.")
        if (amountCents <= 0) throw StoreException("Enter an expense amount greater than zero.")
        val values = ContentValues().apply {
            put("id", nextTransactionId(db, "EXP", "expenses"))
            put("created_at", transactionTimestamp(createdAt))
            put("category", cleanCategory)
            put("amount_cents", amountCents)
            put("discount_cents", maxOf(0, minOf(discountCents, amountCents)))
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(240))
            put("proof_path", proofPath.trim().take(200))
        }
        db.insertOrThrow("expenses", null, values)
    }

    /** Corrects an expense in place; no stock or party balance depends on it. */
    suspend fun updateExpense(
        id: String,
        category: String,
        amountCents: Long,
        note: String,
        discountCents: Long = 0,
        chargeCents: Long = 0,
        proofPath: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        val cleanCategory = category.trim().take(40)
        if (cleanCategory.isEmpty()) throw StoreException("Choose an expense category.")
        if (amountCents <= 0) throw StoreException("Enter an expense amount greater than zero.")
        val values = ContentValues().apply {
            put("category", cleanCategory)
            put("amount_cents", amountCents)
            put("discount_cents", maxOf(0, minOf(discountCents, amountCents)))
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(240))
            put("proof_path", proofPath.trim().take(200))
            if (createdAt != null) put("created_at", transactionTimestamp(createdAt))
        }
        val updated = db.update("expenses", values, "id = ?", arrayOf(id))
        if (updated == 0) throw StoreException("That expense is no longer on this phone.")
        logActivity(db, "updated", "expense", id, "")
    }

    /**
     * Corrects what was paid, the note and the date of a purchase. The item
     * lines stay as recorded: stock already moved with them.
     */
    suspend fun updatePurchase(
        id: String,
        paidCents: Long,
        note: String,
        discountCents: Long = 0,
        chargeCents: Long = 0,
        proofPath: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ) = write { db ->
        val subtotal = db.rawQuery(
            "SELECT COALESCE(SUM(line_total_cents), 0), COUNT(*) FROM purchase_items WHERE purchase_id = ?",
            arrayOf(id),
        ).use { cursor ->
            if (!cursor.moveToFirst()) 0L to 0
            else cursor.getLong(0) to cursor.getInt(1)
        }
        if (subtotal.second == 0) throw StoreException("That purchase is no longer on this phone.")
        val discount = minOf(maxOf(0, discountCents), subtotal.first)
        val charge = maxOf(0, chargeCents)
        val total = subtotal.first - discount + charge
        val paid = minOf(maxOf(0, paidCents), total)
        val values = ContentValues().apply {
            put("total_cents", total)
            put("paid_cents", paid)
            put("discount_cents", discount)
            put("charge_cents", charge)
            putFlow(flow)
            put("note", note.trim().take(240))
            put("proof_path", proofPath.trim().take(200))
            if (createdAt != null) put("created_at", transactionTimestamp(createdAt))
        }
        db.update("purchases", values, "id = ?", arrayOf(id))
        logActivity(db, "updated", "purchase", id, "")
    }

    /* --------------------------------------------------------------- courier */

    suspend fun courier(): CourierData = read { db ->
        val awaiting = db.rawQuery(
            """SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_name
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
               WHERE s.cod_cents > 0 AND s.payout_id IS NULL AND s.reversed_at IS NULL
                 AND s.delivery_status <> 'PAID' AND s.delivery_status <> 'CANCELLED'
                 AND s.delivery_method <> '' AND s.delivery_method <> ? COLLATE NOCASE
                 AND (s.delivery_group = 'Courier'
                      OR (s.delivery_group = '' AND s.delivery_method IS NOT NULL))
               ORDER BY s.created_at ASC, s.id ASC LIMIT 300""",
            arrayOf<String?>(selfPickupPartner),
        ).rows { it.toSale() }
        val buckets = linkedMapOf<String, CourierMethod>()
        awaiting.forEach { sale ->
            val entry = buckets[sale.deliveryMethod] ?: CourierMethod(sale.deliveryMethod, 0, 0)
            buckets[sale.deliveryMethod] = entry.copy(
                orders = entry.orders + 1,
                codCents = entry.codCents + sale.codCents,
            )
        }
        val settledOrders = db.rawQuery(
            """SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_name
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
               WHERE s.payout_id IS NOT NULL
               ORDER BY s.id ASC""",
        ).rows { it.toSale() }.groupBy { it.payoutId.orEmpty() }
        val payouts = db.rawQuery(
            """SELECT p.*, COALESCE(SUM(s.cod_cents), 0) AS settled,
                      COALESCE(SUM(s.delivery_charge_cents), 0) AS delivery_charges, COUNT(s.id) AS order_count
               FROM courier_payouts p LEFT JOIN sales s ON s.payout_id = p.id
               GROUP BY p.id ORDER BY p.created_at DESC, p.id DESC LIMIT 50""",
        ).rows { cursor ->
            val amount = cursor.long("amount_cents")
            val charge = cursor.long("charge_cents")
            val settled = cursor.long("settled")
            val storedExpected = cursor.long("expected_cents")
            val serviceFee = cursor.long("service_fee_cents")
            val deliveryCharges = cursor.long("delivery_charges")
            // COD, then delivery, then the fee: the same chain the sheet shows.
            // Old payouts without a stored expected value are recomputed here.
            val base = (settled - deliveryCharges).coerceAtLeast(0)
            val derivedFee = if (serviceFee > 0) serviceFee else base * cursor.int("service_fee_rate_bps") / 10000
            val derived = (base - derivedFee).coerceAtLeast(0)
            val expected = if (storedExpected > 0) storedExpected else derived
            CourierPayout(
                id = cursor.text("id"),
                createdAt = cursor.text("created_at"),
                method = cursor.text("method"),
                amountCents = amount,
                codCents = settled,
                chargeCents = charge,
                expectedCents = expected,
                varianceCents = amount - expected,
                orderCount = cursor.int("order_count"),
                discountCents = cursor.long("discount_cents"),
                deliveryChargeCents = cursor.long("delivery_charge_cents").takeIf { it > 0 } ?: cursor.long("delivery_charges"),
                serviceFeeCents = cursor.long("service_fee_cents"),
                serviceFeeMode = cursor.text("service_fee_mode").ifBlank { "FIXED" },
                serviceFeeRateBps = cursor.int("service_fee_rate_bps"),
                payoutRef = cursor.textOrNull("payout_ref").orEmpty(),
                accountName = cursor.text("account_name"),
                channelName = cursor.text("channel_name"),
                note = cursor.text("note"),
                orders = settledOrders[cursor.text("id")].orEmpty(),
            )
        }
        val returnCharges = db.rawQuery(
            "SELECT COALESCE(SUM(amount_cents - discount_cents + charge_cents), 0) FROM expenses WHERE category = ?",
            arrayOf(RETURN_COURIER_CATEGORY),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L }
        CourierData(
            awaiting = awaiting,
            methods = buckets.values.sortedByDescending { it.codCents },
            payouts = payouts,
            returnChargesCents = returnCharges,
        )
    }

    suspend fun createPayout(
        method: String,
        orderIds: List<String>,
        amountCents: Long,
        chargeCents: Long,
        note: String,
        discountCents: Long = 0,
        serviceFeeCents: Long = 0,
        serviceFeeMode: String = "FIXED",
        serviceFeeRateBps: Int = 0,
        /** Optional courier reference; copied onto every order this payout settles. */
        payoutRef: String = "",
        flow: MoneyFlow = MoneyFlow(),
        createdAt: String? = null,
    ): CourierPayout = write { db ->
        val cleanMethod = method.trim().take(40)
        if (cleanMethod.isEmpty()) throw StoreException("Choose a delivery method.")
        val ids = orderIds.distinct().filter { it.isNotBlank() }
        if (ids.isEmpty()) throw StoreException("Select at least one order in this payout.")
        val placeholders = ids.joinToString(",") { "?" }
        val sales = db.rawQuery(
            "SELECT * FROM sales WHERE id IN ($placeholders)",
            ids.toTypedArray(),
        ).rows { it.toSale() }
        if (sales.size != ids.size) throw StoreException("One of the orders could not be found.")
        var codTotal = 0L
        var deliveryTotal = 0L
        sales.forEach { sale ->
            if (sale.payoutId != null) throw StoreException("${sale.orderLabel} was already settled.")
            if (!sale.isCourierDelivery) {
                throw StoreException("${sale.orderLabel} is a self pickup order. Collect the cash and mark it paid instead.")
            }
            if (sale.deliveryMethod != cleanMethod) throw StoreException("${sale.orderLabel} is not a $cleanMethod order.")
            if (sale.codCents <= 0) throw StoreException("${sale.orderLabel} has no COD to settle.")
            codTotal += sale.codCents
            deliveryTotal += sale.deliveryChargeCents
        }
        val amount = maxOf(0, amountCents)
        val charge = maxOf(0, chargeCents)
        if (amount <= 0) throw StoreException("Enter the amount the courier sent you.")
        val mode = serviceFeeMode.uppercase().takeIf { it in setOf("PERCENT", "FIXED") } ?: "FIXED"
        val rate = serviceFeeRateBps.coerceIn(0, 10000)
        // COD → minus delivery → minus service fee = the amount we should get.
        // The percentage applies to the amount left after delivery is deducted.
        val base = (codTotal - deliveryTotal).coerceAtLeast(0)
        val serviceFee = if (mode == "PERCENT") base * rate / 10000 else maxOf(0, serviceFeeCents)
        val expected = (base - serviceFee).coerceAtLeast(0)
        val ref = payoutRef.trim().take(60)
        val id = nextTransactionId(db, "PAY", "courier_payouts")
        val now = transactionTimestamp(createdAt)
        val values = ContentValues().apply {
            put("id", id)
            put("created_at", now)
            put("method", cleanMethod)
            put("amount_cents", amount)
            put("charge_cents", charge)
            put("discount_cents", maxOf(0, discountCents))
            put("delivery_charge_cents", deliveryTotal)
            put("service_fee_cents", serviceFee)
            put("service_fee_mode", mode)
            put("service_fee_rate_bps", rate)
            put("expected_cents", expected)
            put("payout_ref", ref)
            putFlow(flow)
            put("note", note.trim().take(240))
        }
        db.insertOrThrow("courier_payouts", null, values)
        logActivity(
            db,
            "created",
            "payout",
            id,
            listOf("$cleanMethod · ${money(amount)} · ${sales.size} orders", ref.takeIf { it.isNotBlank() }?.let { "ref $it" }.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · "),
        )
        ids.forEach { saleId ->
            db.execSQL(
                "UPDATE sales SET payout_id = ?, payout_ref = ?, delivery_status = 'PAID' WHERE id = ?",
                arrayOf<Any?>(id, ref, saleId),
            )
        }
        CourierPayout(
            id = id,
            createdAt = now,
            method = cleanMethod,
            amountCents = amount,
            codCents = codTotal,
            chargeCents = charge,
            expectedCents = expected,
            varianceCents = amount - expected,
            payoutRef = ref,
            orderCount = sales.size,
            discountCents = maxOf(0, discountCents),
            deliveryChargeCents = deliveryTotal,
            serviceFeeCents = serviceFee,
            serviceFeeMode = mode,
            serviceFeeRateBps = rate,
            accountName = flow.accountName,
            channelName = flow.channelName,
            note = note.trim().take(240),
            orders = sales,
        )
    }

    /* --------------------------------------------------------------- profile */

    suspend fun profileInfo(): ProfileInfo? = read { db ->
        val name = setting(db, "shop_name")?.takeIf { it.isNotBlank() } ?: return@read null
        ProfileInfo(
            shopName = name,
            ownerName = setting(db, "owner_name").orEmpty(),
            photoPath = setting(db, "profile_photo").orEmpty(),
        )
    }

    suspend fun updateProfile(shopName: String, ownerName: String, photoPath: String?) = write { db ->
        val name = shopName.trim().take(80)
        if (name.isEmpty()) throw StoreException("Give the shop a name.")
        putSetting(db, "shop_name", name)
        putSetting(db, "owner_name", ownerName.trim().take(80))
        if (photoPath != null) putSetting(db, "profile_photo", photoPath)
    }

    /** Small read/write pair for one-off settings such as the app lock flag. */
    suspend fun flag(key: String): String? = read { db -> setting(db, key) }

    suspend fun setFlag(key: String, value: String) = write { db -> putSetting(db, key, value) }

    /* ------------------------------------------------------------- activity */

    private fun logActivity(db: SQLiteDatabase, action: String, entity: String, entityId: String, detail: String = "") {
        runCatching {
            db.insert(
                "activity_log",
                null,
                ContentValues().apply {
                    put("created_at", nowIso())
                    put("action", action)
                    put("entity", entity)
                    put("entity_id", entityId.take(40))
                    put("detail", detail.take(200))
                },
            )
        }
    }

    /** Pass [action] to read one kind of entry, such as the sync's kept conflicts. */
    suspend fun activity(limit: Int = 200, action: String? = null): List<ActivityEntry> = read { db ->
        val where = if (action.isNullOrBlank()) "" else "WHERE action = ?"
        val args = if (action.isNullOrBlank()) {
            arrayOf(maxOf(1, limit).toString())
        } else {
            arrayOf(action, maxOf(1, limit).toString())
        }
        db.rawQuery(
            "SELECT * FROM activity_log $where ORDER BY id DESC LIMIT ?",
            args,
        ).rows { cursor ->
            ActivityEntry(
                id = cursor.long("id"),
                createdAt = cursor.text("created_at"),
                action = cursor.text("action"),
                entity = cursor.text("entity"),
                entityId = cursor.text("entity_id"),
                detail = cursor.text("detail"),
            )
        }
    }

    /** True when SQLite reports the shop file as sound. */
    suspend fun integrityOk(): Boolean = read { db ->
        db.rawQuery("PRAGMA quick_check", null).use { cursor ->
            cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
        }
    }

    /* ------------------------------------------------------------- auto backup */

    suspend fun autoBackupDue(): Boolean = read { db ->
        val last = setting(db, "auto_backup_at")?.toLongOrNull() ?: 0L
        nowMs() - last >= DAY_MS
    }

    suspend fun markAutoBackup(at: Long = nowMs()) = write { db ->
        putSetting(db, "auto_backup_at", at.toString())
    }

    /** When this phone last wrote a copy on its own, so the app can say so. */
    suspend fun lastAutoBackupAt(): Long = read { db ->
        setting(db, "auto_backup_at")?.toLongOrNull() ?: 0L
    }

    /* ------------------------------------------------------------ day close */

    suspend fun daySummary(dayMillis: Long = nowMs()): DaySummary {
        val start = startOfShopDay(dayMillis)
        val startIso = isoAt(start)
        val endIso = isoAt(start + DAY_MS)
        // Cash movements reuse the cashflow list so a sale, expense, payment and
        // payout are counted exactly the way the Cashflow tab shows them.
        val dayFlows = cashflow().filter { it.createdAt >= startIso && it.createdAt < endIso }
        val cashIn = dayFlows.filter { it.direction == "IN" }.sumOf { it.amountCents }
        val cashOut = dayFlows.filter { it.direction == "OUT" }.sumOf { it.amountCents }
        return read { db ->
            val sales = db.rawQuery(
                "SELECT COUNT(*) AS n, COALESCE(SUM(total_cents), 0) AS total FROM sales " +
                    "WHERE created_at >= ? AND created_at < ? AND reversed_at IS NULL",
                arrayOf(startIso, endIso),
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) to cursor.getLong(1) }
            val cod = linkedMapOf<String, Pair<Int, Long>>()
            db.rawQuery(
                "SELECT delivery_method AS method, COUNT(*) AS n, COALESCE(SUM(cod_cents), 0) AS cod " +
                    "FROM sales WHERE created_at >= ? AND created_at < ? AND reversed_at IS NULL " +
                    "AND cod_cents > 0 AND delivery_method <> '' GROUP BY delivery_method",
                arrayOf(startIso, endIso),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    cod[cursor.getString(0)] = cursor.getInt(1) to cursor.getLong(2)
                }
            }
            val paid = linkedMapOf<String, Long>()
            db.rawQuery(
                "SELECT method, COALESCE(SUM(amount_cents), 0) AS paid FROM courier_payouts " +
                    "WHERE created_at >= ? AND created_at < ? GROUP BY method",
                arrayOf(startIso, endIso),
            ).use { cursor ->
                while (cursor.moveToNext()) paid[cursor.getString(0)] = cursor.getLong(1)
            }
            val lines = (cod.keys + paid.keys).distinct().sorted().map { method ->
                val entry = cod[method] ?: (0 to 0L)
                CourierDayLine(
                    method = method,
                    orders = entry.first,
                    codCents = entry.second,
                    paidCents = paid[method] ?: 0L,
                )
            }
            DaySummary(
                dayKey = shopDayKey(start),
                salesCount = sales.first,
                salesTotalCents = sales.second,
                cashInCents = cashIn,
                cashOutCents = cashOut,
                courier = lines,
            )
        }
    }

    /* --------------------------------------------------------------- search */

    suspend fun search(term: String): List<SearchHit> = read { db ->
        val query = term.trim()
        if (query.length < 2) return@read emptyList()
        val like = "%$query%"
        val hits = mutableListOf<SearchHit>()
        db.rawQuery(
            """SELECT id, order_no, COALESCE(NULLIF(customer_name, ''), 'Walk-in') AS name,
                      customer_phone, total_cents, delivery_status
               FROM sales
               WHERE customer_name LIKE ? OR customer_phone LIKE ? OR id LIKE ?
                     OR CAST(order_no AS TEXT) LIKE ? OR payout_ref LIKE ? OR tracking_id LIKE ?
                     OR id IN (SELECT sale_id FROM sale_items WHERE name LIKE ?)
               ORDER BY created_at DESC, id DESC LIMIT 10""",
            arrayOf(like, like, like, like, like, like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val orderNo = cursor.getInt(1)
                hits += SearchHit(
                    kind = "order",
                    id = cursor.getString(0),
                    title = orderLabel(orderNo, orderPrefix) + " · " + cursor.getString(2),
                    subtitle = money(cursor.getLong(4)) + " · " + DeliveryStatus.fromKey(cursor.getString(5)).label,
                )
            }
        }
        db.rawQuery(
            "SELECT id, name, phone FROM customers WHERE name LIKE ? OR phone LIKE ? ORDER BY name LIMIT 6",
            arrayOf(like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    kind = "customer",
                    id = cursor.getString(0),
                    title = cursor.getString(1).ifBlank { "Customer" },
                    subtitle = cursor.getString(2).orEmpty(),
                    customerId = cursor.getInt(0),
                )
            }
        }
        db.rawQuery(
            "SELECT id, name, phone FROM suppliers WHERE name LIKE ? OR phone LIKE ? ORDER BY name LIMIT 6",
            arrayOf(like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    kind = "supplier",
                    id = cursor.getString(0),
                    title = cursor.getString(1).ifBlank { "Supplier" },
                    subtitle = cursor.getString(2).orEmpty(),
                    supplierId = cursor.getInt(0),
                )
            }
        }
        db.rawQuery(
            "SELECT id, name, sku, stock FROM products WHERE active = 1 AND (name LIKE ? OR sku LIKE ? OR category LIKE ?) ORDER BY name LIMIT 8",
            arrayOf(like, like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    kind = "product",
                    id = cursor.getString(0),
                    title = cursor.getString(1),
                    subtitle = cursor.getString(2).orEmpty() + " · " + cursor.getInt(3) + " in stock",
                )
            }
        }
        db.rawQuery(
            "SELECT id, supplier_name, total_cents, paid_cents, created_at FROM purchases WHERE id LIKE ? OR supplier_name LIKE ? OR note LIKE ? ORDER BY created_at DESC LIMIT 6",
            arrayOf(like, like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val due = maxOf(0, cursor.getLong(2) - cursor.getLong(3))
                hits += SearchHit(
                    kind = "purchase",
                    id = cursor.getString(0),
                    title = "Purchase " + cursor.getString(0),
                    subtitle = cursor.getString(1).ifBlank { "Supplier not recorded" } + " · " +
                        money(cursor.getLong(2)) + if (due > 0) " · ${money(due)} owed" else " · paid",
                )
            }
        }
        db.rawQuery(
            "SELECT id, category, amount_cents, discount_cents, charge_cents, note, created_at FROM expenses WHERE id LIKE ? OR category LIKE ? OR note LIKE ? ORDER BY created_at DESC LIMIT 6",
            arrayOf(like, like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    kind = "expense",
                    id = cursor.getString(0),
                    title = cursor.getString(1).ifBlank { "Expense" },
                    subtitle = money(cursor.getLong(2) - cursor.getLong(3) + cursor.getLong(4)) +
                        cursor.getString(5).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                )
            }
        }
        db.rawQuery(
            "SELECT id, direction, amount_cents, note FROM other_payments WHERE id LIKE ? OR note LIKE ? ORDER BY created_at DESC LIMIT 4",
            arrayOf(like, like),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    kind = "ledger",
                    id = cursor.getString(0),
                    title = if (cursor.getString(1).equals("IN", true)) "Money in" else "Money out",
                    subtitle = money(cursor.getLong(2)) +
                        cursor.getString(3).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                )
            }
        }
        hits
    }

    /* ------------------------------------------------------------- dashboard */

    suspend fun dashboard(range: SalesRange): DashboardData = read { db ->
        val effective = if (range == SalesRange.ALL) SalesRange.TODAY else range
        val days = when (effective) {
            SalesRange.LAST_30 -> 30
            SalesRange.LAST_7 -> 7
            else -> 1
        }
        val todayStart = startOfShopDay(nowMs())
        val start = todayStart - (days - 1) * DAY_MS
        val end = todayStart + DAY_MS
        val startIso = isoAt(start)
        val endIso = isoAt(end)

        val sales = db.rawQuery(
            "SELECT * FROM sales WHERE created_at >= ? AND created_at < ? AND reversed_at IS NULL ORDER BY created_at ASC",
            arrayOf(startIso, endIso),
        ).rows { it.toSale() }

        var revenue = 0L
        var cost = 0L
        var discount = 0L
        var chargeTotal = 0L
        var advance = 0L
        var cod = 0L
        var due = 0L
        val buckets = linkedMapOf<String, Pair<Long, Int>>()
        repeat(days) { index ->
            buckets[shopDayKey(start + index * DAY_MS)] = 0L to 0
        }
        sales.forEach { sale ->
            revenue += sale.totalCents
            cost += sale.costCents
            discount += sale.discountCents
            chargeTotal += sale.chargeCents
            advance += sale.advanceCents
            cod += sale.codCents
            due += sale.dueCents
            val key = shopDayKey(parseMillis(sale.createdAt) ?: start)
            val entry = buckets[key]
            if (entry != null) buckets[key] = (entry.first + sale.totalCents) to (entry.second + 1)
        }
        val expenses = db.rawQuery(
            "SELECT COALESCE(SUM(amount_cents - discount_cents + charge_cents), 0) FROM expenses " +
                "WHERE created_at >= ? AND created_at < ?",
            arrayOf(startIso, endIso),
        ).use { cursor -> cursor.moveToFirst(); cursor.getLong(0) }
        val courierCharges = db.rawQuery(
            "SELECT COALESCE(SUM(charge_cents), 0) FROM courier_payouts WHERE created_at >= ? AND created_at < ?",
            arrayOf(startIso, endIso),
        ).use { cursor -> cursor.moveToFirst(); cursor.getLong(0) }

        val totals = DashboardTotals(
            revenueCents = revenue,
            costCents = cost,
            profitCents = revenue - cost,
            salesCount = sales.size,
            advanceCents = advance,
            codCents = cod,
            dueCents = due,
            discountCents = discount,
            chargeCents = chargeTotal,
            expensesCents = expenses,
            courierChargeCents = courierCharges,
            netProfitCents = revenue - cost - expenses - courierCharges,
        )

        val topProducts = db.rawQuery(
            """SELECT si.name AS name, SUM(si.qty) AS qty, SUM(si.line_total_cents) AS revenue,
                      SUM(si.line_total_cents - si.qty * si.unit_cost_cents) AS profit
               FROM sale_items si JOIN sales s ON s.id = si.sale_id
               WHERE s.created_at >= ? AND s.created_at < ? AND s.reversed_at IS NULL
               GROUP BY si.name ORDER BY revenue DESC LIMIT 6""",
            arrayOf(startIso, endIso),
        ).rows { cursor ->
            TopProduct(
                name = cursor.text("name"),
                qty = cursor.int("qty"),
                revenueCents = cursor.long("revenue"),
                profitCents = cursor.long("profit"),
            )
        }

        val lowStock = db.rawQuery(
            "SELECT * FROM products WHERE active = 1 AND stock <= low_stock " +
                "ORDER BY (stock - low_stock) ASC, name COLLATE NOCASE ASC LIMIT 8",
        ).rows { it.toProduct() }

        val receivables = loadReceivables(db)
        val debtors = db.rawQuery("SELECT * FROM customers").rows { it.toCustomer() }
            .map { customer ->
                val info = receivables[customer.id]
                Debtor(
                    id = customer.id,
                    name = customer.name,
                    phone = customer.phone,
                    balanceCents = info?.balance ?: 0,
                    overdueCents = info?.overdue ?: 0,
                    oldestDays = info?.oldestDays,
                )
            }
            .filter { it.balanceCents > 0 }
            .sortedByDescending { it.balanceCents }

        DashboardData(
            range = effective.wire,
            days = days,
            totals = totals,
            series = buckets.map { (day, value) -> SeriesPoint(day, value.first, value.second) },
            topProducts = topProducts,
            lowStock = lowStock,
            receivables = Receivables(
                owedCents = debtors.sumOf { it.balanceCents },
                overdueCents = debtors.sumOf { it.overdueCents },
                debtorCount = debtors.size,
                debtors = debtors.take(5),
            ),
        )
    }

    /* ------------------------------------------------------------ backup I/O */

    suspend fun backup(): BackupDocument = read { db ->
        val data = JSONObject()
        BACKUP_TABLES.forEach { table ->
            val rows = db.rawQuery("SELECT * FROM ${table.name}", null).rows { cursor ->
                val row = JSONObject()
                table.columns.forEach { column ->
                    val index = cursor.getColumnIndex(column)
                    if (index >= 0 && !cursor.isNull(index)) {
                        if (column in table.numeric) {
                            row.put(column, cursor.getLong(index))
                        } else {
                            row.put(column, cursor.getString(index))
                        }
                    }
                }
                row
            }
            data.put(table.name, JSONArray(rows))
        }
        val raw = JSONObject().apply {
            put("version", 1)
            put("createdAt", nowIso())
            put("shop", JSONObject().put("name", setting(db, "shop_name") ?: "My Shop"))
            put("orderSeq", setting(db, "order_seq") ?: "0")
            put("data", data)
        }.toString()
        BackupDocument(
            raw = raw,
            createdAt = nowIso(),
            shopName = setting(db, "shop_name") ?: "My Shop",
            rowCount = data.keys().asSequence().sumOf { data.getJSONArray(it).length() },
            tables = data.keys().asSequence().associateWith { data.getJSONArray(it).length() },
        )
    }

    suspend fun restoreBackup(raw: String): Int = write { db ->
        val json = runCatching { JSONObject(raw) }.getOrNull()
            ?: throw StoreException("That file is not a GammaERP backup.")
        val payload = json.optJSONObject("data")
            ?: throw StoreException("That file is not a GammaERP backup.")
        // Replacing is allowed on a used shop: BackupViewModel writes a safety
        // copy first, and this is how a shop recovers from a bad import or
        // moves its history onto a new phone.
        BACKUP_TABLES.forEach { table -> db.delete(table.name, null, null) }
        var inserted = 0
        BACKUP_TABLES.forEach { table ->
            val rows = payload.optJSONArray(table.name) ?: return@forEach
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val present = table.columns.filter { row.has(it) && !row.isNull(it) }
                if (present.isEmpty()) continue
                val values = ContentValues()
                present.forEach { column ->
                    val value = row.get(column)
                    when {
                        column in table.numeric -> values.put(column, (value as? Number)?.toLong() ?: value.toString().toLongOrNull() ?: 0L)
                        value is Number -> values.put(column, value.toLong())
                        value is Boolean -> values.put(column, if (value) 1L else 0L)
                        else -> values.put(column, value.toString())
                    }
                }
                db.insertOrThrow(table.name, null, values)
                inserted += 1
            }
        }
        val shop = json.optJSONObject("shop")?.optString("name").orEmpty()
        if (shop.isNotBlank()) putSetting(db, "shop_name", shop.take(80))
        val orderSeq = json.optString("orderSeq")
        if (orderSeq.isNotBlank()) {
            putSetting(db, "order_seq", orderSeq)
        } else {
            // Older files have no sequence: continue after the highest restored number.
            val maxOrder = db.rawQuery("SELECT COALESCE(MAX(order_no), 0) FROM sales").use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
            putSetting(db, "order_seq", maxOrder.toString())
        }
        _shopRevision.value += 1
        inserted
    }

    /** Imports one exported table CSV atomically while retaining stable row IDs and links. */
    suspend fun importCsvRows(tableName: String, headers: List<String>, rows: List<List<String>>): Int = write { db ->
        val table = BACKUP_TABLES.firstOrNull { it.name == tableName }
            ?: throw StoreException("That CSV module cannot be imported.")
        val columns = headers.map { it.trim() }
        if (columns.isEmpty() || columns.any { it !in table.columns } || columns.distinct().size != columns.size) {
            throw StoreException("The CSV columns do not match the selected module. Export a sample CSV first.")
        }
        if (rows.isEmpty()) throw StoreException("The CSV has no data rows.")
        var count = 0
        rows.filter { it.any(String::isNotBlank) }.forEachIndexed { index, row ->
            val values = ContentValues()
            columns.forEachIndexed { columnIndex, column ->
                val raw = row.getOrNull(columnIndex)?.trim().orEmpty()
                if (raw.isBlank()) return@forEachIndexed
                if (column in table.numeric) {
                    val number = raw.toLongOrNull() ?: throw StoreException("Row ${index + 2}: $column must be a whole number.")
                    values.put(column, number)
                } else values.put(column, raw)
            }
            if ("created_at" in table.columns && (!values.containsKey("created_at") || values.getAsString("created_at").isNullOrBlank())) {
                values.put("created_at", nowIso())
            }
            if (table.name in setOf("sales", "purchases", "expenses", "payments", "supplier_payments", "transfers", "courier_payouts") && !values.containsKey("id")) {
                val id = when (table.name) {
                    "sales" -> {
                        val orderNo = nextOrderNo(db)
                        if (!values.containsKey("order_no")) values.put("order_no", orderNo)
                        orderLabel(values.getAsInteger("order_no") ?: orderNo)
                    }
                    "purchases" -> nextTransactionId(db, "PUR", table.name)
                    "expenses" -> nextTransactionId(db, "EXP", table.name)
                    "payments" -> nextTransactionId(db, "PIN", table.name)
                    "supplier_payments" -> nextTransactionId(db, "POU", table.name)
                    "transfers" -> nextTransactionId(db, "TRN", table.name)
                    else -> nextTransactionId(db, "PAY", table.name)
                }
                values.put("id", id)
            }
            if (values.size() == 0) throw StoreException("Row ${index + 2} is empty.")
            try {
                db.insertOrThrow(table.name, null, values)
            } catch (caught: Exception) {
                throw StoreException("Row ${index + 2} could not be added. Check required fields, links, and duplicate IDs.")
            }
            count++
        }
        if (count == 0) throw StoreException("No usable rows were found in that CSV.")
        if (table.name == "sales") {
            val maxOrder = db.rawQuery("SELECT COALESCE(MAX(order_no), 0) FROM sales", null).use { c -> c.moveToFirst(); c.getInt(0) }
            putSetting(db, "order_seq", maxOrder.toString())
        }
        _shopRevision.value += 1
        count
    }

    /* --------------------------------------------------------------- wallets */

    suspend fun wallets(): WalletData = read { db ->
        val accounts = db.rawQuery(
            """SELECT a.*,
                 a.opening_cents
                 + COALESCE((SELECT SUM(s.advance_cents) FROM sales s
                             WHERE s.account_id = a.id), 0)
                 + COALESCE((SELECT SUM(p.amount_cents - p.charge_cents) FROM payments p
                             WHERE p.account_id = a.id), 0)
                 + COALESCE((SELECT SUM(cp.amount_cents) FROM courier_payouts cp
                             WHERE cp.account_id = a.id), 0)
                 + COALESCE((SELECT SUM(t.amount_cents - t.charge_cents + t.discount_cents)
                             FROM transfers t WHERE t.to_account_id = a.id), 0)
                 - COALESCE((SELECT SUM(pu.paid_cents) FROM purchases pu
                             WHERE pu.account_id = a.id), 0)
                 - COALESCE((SELECT SUM(sp.amount_cents + sp.charge_cents) FROM supplier_payments sp
                             WHERE sp.account_id = a.id), 0)
                 - COALESCE((SELECT SUM(e.amount_cents - e.discount_cents + e.charge_cents)
                             FROM expenses e WHERE e.account_id = a.id), 0)
                 + COALESCE((SELECT SUM(op.amount_cents - op.charge_cents) FROM other_payments op WHERE op.account_id = a.id AND op.direction = 'IN'), 0)
                 - COALESCE((SELECT SUM(op.amount_cents + op.charge_cents) FROM other_payments op WHERE op.account_id = a.id AND op.direction = 'OUT'), 0)
                 - COALESCE((SELECT SUM(t.amount_cents) FROM transfers t
                             WHERE t.from_account_id = a.id), 0) AS balance
               FROM accounts a ORDER BY a.name COLLATE NOCASE ASC""",
        ).rows { cursor ->
            WalletAccount(
                id = cursor.int("id"),
                name = cursor.text("name"),
                openingCents = cursor.long("opening_cents"),
                balanceCents = cursor.long("balance"),
                createdAt = cursor.text("created_at"),
            )
        }
        val channels = db.rawQuery(
            """SELECT c.*, COALESCE(a.name, '') AS account_name FROM channels c
               LEFT JOIN accounts a ON a.id = c.account_id
               ORDER BY a.name COLLATE NOCASE ASC, c.name COLLATE NOCASE ASC""",
        ).rows { cursor ->
            WalletChannel(
                id = cursor.int("id"),
                accountId = cursor.int("account_id"),
                accountName = cursor.text("account_name"),
                name = cursor.text("name"),
                createdAt = cursor.text("created_at"),
            )
        }
        WalletData(accounts = accounts, channels = channels, transfers = readTransfers(db))
    }

    private fun readTransfers(db: SQLiteDatabase, limit: Int = 100): List<Transfer> = db.rawQuery(
        "SELECT * FROM transfers ORDER BY created_at DESC, id DESC LIMIT ?",
        arrayOf(minOf(200, maxOf(1, limit)).toString()),
    ).rows { cursor ->
        Transfer(
            id = cursor.text("id"),
            createdAt = cursor.text("created_at"),
            fromAccountId = cursor.intOrNull("from_account_id"),
            fromAccountName = cursor.text("from_account_name"),
            toAccountId = cursor.intOrNull("to_account_id"),
            toAccountName = cursor.text("to_account_name"),
            channelName = cursor.text("channel_name"),
            amountCents = cursor.long("amount_cents"),
            discountCents = cursor.long("discount_cents"),
            chargeCents = cursor.long("charge_cents"),
            note = cursor.text("note"),
        )
    }

    suspend fun otherPayments(limit: Int = 200): List<OtherPayment> = read { db ->
        db.rawQuery(
            "SELECT * FROM other_payments ORDER BY created_at DESC, id DESC LIMIT ?",
            arrayOf(minOf(500, maxOf(1, limit)).toString()),
        ).rows { cursor ->
            OtherPayment(
                id = cursor.text("id"),
                direction = cursor.text("direction").ifBlank { "IN" },
                amountCents = cursor.long("amount_cents"),
                chargeCents = cursor.long("charge_cents"),
                accountName = cursor.text("account_name"),
                channelName = cursor.text("channel_name"),
                note = cursor.text("note"),
                createdAt = cursor.text("created_at"),
            )
        }
    }

    suspend fun addOtherPayment(
        direction: String,
        amountCents: Long,
        chargeCents: Long,
        flow: MoneyFlow = MoneyFlow(),
        note: String = "",
        createdAt: String? = null,
    ): String = write { db ->
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        val dir = if (direction.equals("OUT", true)) "OUT" else "IN"
        val id = nextTransactionId(db, if (dir == "IN") "OIN" else "OOU", "other_payments")
        val values = ContentValues().apply {
            put("id", id)
            put("created_at", transactionTimestamp(createdAt))
            put("direction", dir)
            put("amount_cents", amountCents)
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(160))
        }
        db.insertOrThrow("other_payments", null, values)
        id
    }

    /**
     * Corrects a recorded outside payment in place. The row keeps its id, so a
     * sync sends one edit instead of a delete plus a new record.
     */
    suspend fun updateOtherPayment(
        id: String,
        direction: String,
        amountCents: Long,
        chargeCents: Long,
        flow: MoneyFlow = MoneyFlow(),
        note: String = "",
        createdAt: String? = null,
    ): String = write { db ->
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        val existing = db.rawQuery("SELECT created_at FROM other_payments WHERE id = ?", arrayOf(id))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: throw StoreException("That payment is no longer on this phone.")
        val dir = if (direction.equals("OUT", true)) "OUT" else "IN"
        val values = ContentValues().apply {
            put("id", id)
            put("created_at", if (createdAt.isNullOrBlank()) existing else transactionTimestamp(createdAt))
            put("direction", dir)
            put("amount_cents", amountCents)
            put("charge_cents", maxOf(0, chargeCents))
            putFlow(flow)
            put("note", note.trim().take(160))
        }
        db.insertWithOnConflict("other_payments", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        logActivity(db, "edited", "other payment", id, "${if (dir == "IN") "In" else "Out"} ${money(amountCents)}")
        id
    }

    suspend fun deleteOtherPayment(id: String) = write { db ->
        val removed = db.delete("other_payments", "id = ?", arrayOf(id))
        if (removed == 0) throw StoreException("That payment is no longer on this phone.")
        logActivity(db, "deleted", "other payment", id, "")
    }

    suspend fun transfers(limit: Int = 100): List<Transfer> = read { db -> readTransfers(db, limit) }

    suspend fun cashflow(limit: Int = 10_000): List<CashflowEntry> = read { db ->
        val entries = mutableListOf<CashflowEntry>()
        db.rawQuery("""SELECT s.*, (SELECT group_concat(si.name || CASE WHEN si.variant_label != '' THEN ' · ' || si.variant_label ELSE '' END || ' × ' || si.qty, ', ') FROM sale_items si WHERE si.sale_id=s.id) AS item_details FROM sales s WHERE s.advance_cents > 0""", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Sale", "IN", c.long("advance_cents"), c.text("account_name"), c.text("customer_name"), orderLabel(c.intOrNull("order_no")), listOf(c.text("item_details"), "Total ${money(c.long("total_cents"))} · COD ${money(c.long("cod_cents"))}", "Delivery ${c.text("delivery_method")}", c.text("note")).filter { it.isNotBlank() }.joinToString(" · "))
        }
        db.rawQuery("""SELECT p.*, (SELECT group_concat(pi.name || ' × ' || pi.qty, ', ') FROM purchase_items pi WHERE pi.purchase_id=p.id) AS item_details FROM purchases p WHERE p.paid_cents > 0""", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Purchase", "OUT", c.long("paid_cents"), c.text("account_name"), c.text("supplier_name"), c.text("id"), listOf(c.text("item_details"), "Total ${money(c.long("total_cents"))}", c.text("note")).filter { it.isNotBlank() }.joinToString(" · "))
        }
        db.rawQuery("SELECT id, created_at, category, amount_cents, discount_cents, charge_cents, account_name, note FROM expenses WHERE category != 'Courier return estimate'", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Expense", "OUT", c.long("amount_cents") - c.long("discount_cents") + c.long("charge_cents"), c.text("account_name"), c.text("category"), c.text("id"), "Amount ${money(c.long("amount_cents"))} · discount ${money(c.long("discount_cents"))} · fee ${money(c.long("charge_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        }
        db.rawQuery("SELECT p.id, p.created_at, p.amount_cents, p.account_name, p.note, p.method, p.charge_cents, c.name AS party FROM payments p LEFT JOIN customers c ON c.id=p.customer_id", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Payment in", "IN", maxOf(0, c.long("amount_cents") - c.long("charge_cents")), c.text("account_name"), c.text("party"), c.text("id"), "${c.text("method")} · fee ${money(c.long("charge_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        }
        db.rawQuery("SELECT id, created_at, direction, amount_cents, charge_cents, account_name, note FROM other_payments", null).use { c ->
            while (c.moveToNext()) {
                val dir = c.text("direction")
                val isIn = dir.equals("IN", true)
                entries += CashflowEntry(c.text("id"), c.text("created_at"), if (isIn) "Money in" else "Money out", if (isIn) "IN" else "OUT", if (isIn) c.long("amount_cents") - c.long("charge_cents") else c.long("amount_cents") + c.long("charge_cents"), c.text("account_name"), "Outside", c.text("id"), "${if (isIn) "In" else "Out"} ${money(c.long("amount_cents"))} · fee ${money(c.long("charge_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
            }
        }
        db.rawQuery("SELECT p.id, p.created_at, p.amount_cents, p.account_name, p.note, p.method, p.charge_cents, s.name AS party FROM supplier_payments p LEFT JOIN suppliers s ON s.id=p.supplier_id", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Payment out", "OUT", c.long("amount_cents") + c.long("charge_cents"), c.text("account_name"), c.text("party"), c.text("id"), "${c.text("method")} · fee ${money(c.long("charge_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        }
        db.rawQuery("SELECT * FROM courier_payouts", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Courier payout", "IN", c.long("amount_cents"), c.text("account_name"), c.text("method"), c.text("id"), "Expected ${money(c.long("expected_cents"))} · delivery ${money(c.long("delivery_charge_cents"))} · service fee ${money(c.long("service_fee_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        }
        db.rawQuery("SELECT id, created_at, from_account_name, to_account_name, amount_cents, discount_cents, charge_cents, channel_name, note FROM transfers", null).use { c ->
            while (c.moveToNext()) entries += CashflowEntry(c.text("id"), c.text("created_at"), "Transfer", "MOVE", c.long("amount_cents"), "${c.text("from_account_name")} → ${c.text("to_account_name")}", c.text("channel_name"), c.text("id"), "Moved ${money(c.long("amount_cents"))} · fee ${money(c.long("charge_cents"))} · discount ${money(c.long("discount_cents"))}" + c.text("note").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
        }
        entries.sortedByDescending { parseMillis(it.createdAt) ?: 0L }.take(limit.coerceIn(1, 100_000))
    }

    suspend fun createAccount(name: String, openingCents: Long): WalletAccount = write { db ->
        val clean = name.trim().take(80)
        if (clean.isEmpty()) throw StoreException("Give the account a name.")
        val exists = db.rawQuery("SELECT id FROM accounts WHERE name = ? COLLATE NOCASE", arrayOf(clean))
            .use { it.moveToFirst() }
        if (exists) throw StoreException("An account called $clean already exists.")
        val id = db.insertOrThrow(
            "accounts",
            null,
            ContentValues().apply {
                put("name", clean)
                put("opening_cents", maxOf(0, openingCents))
                put("created_at", nowIso())
            },
        ).toInt()
        WalletAccount(id = id, name = clean, openingCents = maxOf(0, openingCents))
    }

    suspend fun updateAccount(id: Int, name: String, openingCents: Long) = write { db ->
        val clean = name.trim().take(80)
        if (clean.isEmpty()) throw StoreException("Give the account a name.")
        val values = ContentValues().apply {
            put("name", clean)
            put("opening_cents", maxOf(0, openingCents))
        }
        val updated = db.update("accounts", values, "id = ?", arrayOf(id.toString()))
        if (updated == 0) throw StoreException("Account not found.")
    }

    suspend fun deleteAccount(id: Int) = write { db ->
        val used = db.rawQuery(
            """SELECT (SELECT COUNT(*) FROM sales WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM payments WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM purchases WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM expenses WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM other_payments WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM supplier_payments WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM courier_payouts WHERE account_id = ?)
                    + (SELECT COUNT(*) FROM transfers WHERE from_account_id = ? OR to_account_id = ?)""",
            Array(9) { id.toString() },
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        if (used > 0) {
            throw StoreException("This account is used by $used records, so it cannot be deleted.")
        }
        db.delete("channels", "account_id = ?", arrayOf(id.toString()))
        db.delete("accounts", "id = ?", arrayOf(id.toString()))
    }

    suspend fun createChannel(accountId: Int, name: String): WalletChannel = write { db ->
        val clean = name.trim().take(60)
        if (clean.isEmpty()) throw StoreException("Give the channel a name.")
        val account = db.rawQuery("SELECT name FROM accounts WHERE id = ?", arrayOf(accountId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }
            ?: throw StoreException("Account not found.")
        val id = db.insertOrThrow(
            "channels",
            null,
            ContentValues().apply {
                put("account_id", accountId)
                put("name", clean)
                put("created_at", nowIso())
            },
        ).toInt()
        WalletChannel(id = id, accountId = accountId, accountName = account, name = clean)
    }

    suspend fun updateChannel(id: Int, name: String) = write { db ->
        val clean = name.trim().take(60)
        if (clean.isEmpty()) throw StoreException("Give the channel a name.")
        val updated = db.update(
            "channels",
            ContentValues().apply { put("name", clean) },
            "id = ?",
            arrayOf(id.toString()),
        )
        if (updated == 0) throw StoreException("Channel not found.")
    }

    suspend fun deleteChannel(id: Int) = write { db ->
        val used = db.rawQuery(
            """SELECT (SELECT COUNT(*) FROM sales WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM payments WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM purchases WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM expenses WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM supplier_payments WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM courier_payouts WHERE channel_id = ?)
                    + (SELECT COUNT(*) FROM transfers WHERE channel_id = ?)""",
            Array(7) { id.toString() },
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        if (used > 0) throw StoreException("This channel is used by $used records, so it cannot be deleted.")
        db.delete("channels", "id = ?", arrayOf(id.toString()))
    }

    suspend fun createTransfer(
        fromAccountId: Int,
        toAccountId: Int,
        channelId: Int?,
        channelName: String,
        amountCents: Long,
        discountCents: Long,
        chargeCents: Long,
        note: String,
        createdAt: String? = null,
    ): Transfer = write { db ->
        if (fromAccountId == toAccountId) throw StoreException("Pick two different accounts.")
        if (amountCents <= 0) throw StoreException("Enter an amount greater than zero.")
        fun nameOf(id: Int): String = db.rawQuery("SELECT name FROM accounts WHERE id = ?", arrayOf(id.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else "" }
        val from = nameOf(fromAccountId)
        val to = nameOf(toAccountId)
        if (from.isBlank() || to.isBlank()) throw StoreException("Account not found.")
        val id = nextTransactionId(db, "TRN", "transfers")
        val now = transactionTimestamp(createdAt)
        db.insertOrThrow(
            "transfers",
            null,
            ContentValues().apply {
                put("id", id)
                put("created_at", now)
                put("from_account_id", fromAccountId)
                put("from_account_name", from)
                put("to_account_id", toAccountId)
                put("to_account_name", to)
                if (channelId == null) putNull("channel_id") else put("channel_id", channelId)
                put("channel_name", channelName.trim().take(60))
                put("amount_cents", amountCents)
                put("discount_cents", maxOf(0, discountCents))
                put("charge_cents", maxOf(0, chargeCents))
                put("note", note.trim().take(240))
            },
        )
        Transfer(
            id = id,
            createdAt = now,
            fromAccountId = fromAccountId,
            fromAccountName = from,
            toAccountId = toAccountId,
            toAccountName = to,
            channelName = channelName.trim().take(60),
            amountCents = amountCents,
            discountCents = maxOf(0, discountCents),
            chargeCents = maxOf(0, chargeCents),
            note = note.trim().take(240),
        )
    }

    /* ----------------------------------------------------- delivery methods */

    suspend fun deliveryMethods(): List<DeliveryMethod> = read { db ->
        db.rawQuery(
            "SELECT id, name, group_name FROM delivery_methods " +
                "ORDER BY position ASC, name COLLATE NOCASE ASC",
        ).rows { cursor ->
            DeliveryMethod(
                id = cursor.int("id"),
                name = cursor.text("name"),
                group = cursor.text("group_name").ifBlank { COURIER_GROUP },
            )
        }
    }

    suspend fun addDeliveryMethod(name: String, group: String = COURIER_GROUP) = write { db ->
        val clean = name.trim().take(40)
        if (clean.isEmpty()) throw StoreException("Give the delivery method a name.")
        val exists = db.rawQuery("SELECT id FROM delivery_methods WHERE name = ? COLLATE NOCASE", arrayOf(clean))
            .use { it.moveToFirst() }
        if (exists) throw StoreException("$clean is already in the list.")
        val position = db.rawQuery("SELECT COALESCE(MAX(position), 0) + 1 FROM delivery_methods").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        db.insertOrThrow(
            "delivery_methods",
            null,
            ContentValues().apply {
                put("name", clean)
                put("position", position)
                put("group_name", cleanGroup(group))
            },
        )
    }

    suspend fun updateDeliveryMethod(id: Int, name: String, group: String) = write { db ->
        val clean = name.trim().take(40)
        if (clean.isEmpty()) throw StoreException("Give the delivery method a name.")
        val groupName = cleanGroup(group)
        val previous = db.rawQuery("SELECT name FROM delivery_methods WHERE id = ?", arrayOf(id.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }
            ?: throw StoreException("Delivery method not found.")
        db.update(
            "delivery_methods",
            ContentValues().apply {
                put("name", clean)
                put("group_name", groupName)
            },
            "id = ?",
            arrayOf(id.toString()),
        )
        // Orders keep their own snapshot, so a rename must carry the old name over.
        if (previous != clean) {
            db.execSQL(
                "UPDATE sales SET delivery_method = ? WHERE delivery_method = ? COLLATE NOCASE",
                arrayOf<Any?>(clean, previous),
            )
            db.execSQL(
                "UPDATE courier_payouts SET method = ? WHERE method = ? COLLATE NOCASE",
                arrayOf<Any?>(clean, previous),
            )
        }
        db.execSQL(
            "UPDATE sales SET delivery_group = ? WHERE delivery_method = ? COLLATE NOCASE AND delivery_group <> ''",
            arrayOf<Any?>(groupName, clean),
        )
    }

    private fun cleanGroup(group: String): String = group.trim().take(40).ifBlank { COURIER_GROUP }

    suspend fun deleteDeliveryMethod(id: Int) = write { db ->
        db.delete("delivery_methods", "id = ?", arrayOf(id.toString()))
    }

    /* ---------------------------------------------------------- receivables */

    private class Receivable {
        var balance = 0L
        var overdue = 0L
        var age0 = 0L
        var age30 = 0L
        var age60 = 0L
        var oldestDays: Int? = null
    }

    private fun loadReceivables(db: SQLiteDatabase): Map<Int, Receivable> {
        receivablesCache?.let { (cachedRevision, value) -> if (cachedRevision == revision) return value }
        val creditSales = db.rawQuery(
            """SELECT customer_id, MAX(0, total_cents - advance_cents - cod_cents) AS due_cents, created_at
               FROM sales
               WHERE customer_id IS NOT NULL AND reversed_at IS NULL
                 AND total_cents - advance_cents - cod_cents > 0
               ORDER BY created_at ASC, id ASC""",
        ).rows { cursor ->
            Triple(cursor.int("customer_id"), cursor.long("due_cents"), cursor.text("created_at"))
        }
        val payments = db.rawQuery(
            "SELECT customer_id, amount_cents FROM payments WHERE sale_id = '' ORDER BY created_at ASC, id ASC",
        ).rows { cursor -> cursor.int("customer_id") to cursor.long("amount_cents") }

        val pools = mutableMapOf<Int, Long>()
        payments.forEach { (customerId, amount) -> pools[customerId] = (pools[customerId] ?: 0) + amount }
        val now = nowMs()
        val result = mutableMapOf<Int, Receivable>()
        creditSales.forEach { (customerId, dueCents, createdAt) ->
            val available = pools[customerId] ?: 0
            val applied = minOf(available, dueCents)
            pools[customerId] = available - applied
            val outstanding = dueCents - applied
            val entry = result.getOrPut(customerId) { Receivable() }
            entry.balance += outstanding
            if (outstanding > 0) {
                val days = ((now - (parseMillis(createdAt) ?: now)) / DAY_MS).toInt()
                when {
                    days > 60 -> entry.age60 += outstanding
                    days > 30 -> entry.age30 += outstanding
                    else -> entry.age0 += outstanding
                }
                entry.oldestDays = maxOf(entry.oldestDays ?: 0, days)
            }
        }
        result.values.forEach { entry -> entry.overdue = entry.age30 + entry.age60 }
        receivablesCache = revision to result
        return result
    }

    /* ------------------------------------------------------------- reset all */

    /** Wipes every record and the shop profile, returning the app to first run. */
    suspend fun clearEverything() = write { db ->
        ALL_TABLES.forEach { table -> db.delete(table, null, null) }
        _shopRevision.value += 1
    }

    /* ---------------------------------------------------------- backup tables */

    private data class BackupTable(val name: String, val columns: List<String>, val numeric: Set<String>)

    private val ALL_TABLES = listOf(
        "settings", "products", "product_variants", "customers", "suppliers", "sales", "sale_items", "payments",
        "stock_movements", "purchases", "purchase_items", "supplier_payments", "expenses",
        "courier_payouts", "accounts", "channels", "transfers", "expense_categories", "other_payments",
    )

    private val BACKUP_TABLES = listOf(
        BackupTable(
            "products",
            listOf("id", "name", "sku", "category", "price_cents", "cost_cents", "stock", "low_stock", "active", "image_uri", "created_at"),
            setOf("id", "price_cents", "cost_cents", "stock", "low_stock", "active"),
        ),
        BackupTable("product_variants", listOf("id", "product_id", "label", "sku", "stock", "attributes"), setOf("id", "product_id", "stock")),
        BackupTable("customers", listOf("id", "name", "phone", "address", "note", "created_at"), setOf("id")),
        BackupTable(
            "sales",
            listOf(
                "id", "created_at", "order_no", "customer_id", "customer_name", "customer_phone", "customer_address",
                "delivery_method", "payment_method", "subtotal_cents", "discount_cents", "delivery_charge_cents", "extra_charge_cents", "charge_cents", "total_cents",
                "advance_cents", "cod_cents", "cost_cents", "account_id", "account_name", "channel_id", "channel_name",
                "note", "payout_id", "payout_ref", "reversed_at", "reversal_kind", "reversal_note", "delivery_status",
            ),
            setOf(
                "order_no", "customer_id", "subtotal_cents", "discount_cents", "delivery_charge_cents", "extra_charge_cents", "charge_cents", "total_cents",
                "advance_cents", "cod_cents", "cost_cents", "account_id", "channel_id",
            ),
        ),
        BackupTable(
            "sale_items",
            listOf("id", "sale_id", "product_id", "variant_id", "variant_label", "name", "qty", "unit_price_cents", "unit_cost_cents", "line_total_cents"),
            setOf("id", "product_id", "qty", "unit_price_cents", "unit_cost_cents", "line_total_cents"),
        ),
        BackupTable(
            "payments",
            listOf(
                "id", "customer_id", "sale_id", "amount_cents", "method", "charge_cents", "account_id", "account_name",
                "channel_id", "channel_name", "note", "created_at",
            ),
            setOf("customer_id", "amount_cents", "charge_cents", "account_id", "channel_id"),
        ),
        BackupTable(
            "stock_movements",
            listOf("id", "product_id", "qty_delta", "reason", "unit_cost_cents", "supplier", "note", "created_at"),
            setOf("id", "product_id", "qty_delta", "unit_cost_cents"),
        ),
        BackupTable("suppliers", listOf("id", "name", "phone", "address", "note", "created_at"), setOf("id")),
        BackupTable(
            "purchases",
            listOf(
                "id", "created_at", "supplier_id", "supplier_name", "total_cents", "paid_cents", "discount_cents",
                "charge_cents", "account_id", "account_name", "channel_id", "channel_name", "note",
            ),
            setOf("supplier_id", "total_cents", "paid_cents", "discount_cents", "charge_cents", "account_id", "channel_id"),
        ),
        BackupTable(
            "purchase_items",
            listOf("id", "purchase_id", "product_id", "name", "qty", "unit_cost_cents", "line_total_cents"),
            setOf("id", "product_id", "qty", "unit_cost_cents", "line_total_cents"),
        ),
        BackupTable(
            "supplier_payments",
            listOf(
                "id", "supplier_id", "amount_cents", "method", "charge_cents", "account_id", "account_name",
                "channel_id", "channel_name", "note", "created_at",
            ),
            setOf("supplier_id", "amount_cents", "charge_cents", "account_id", "channel_id"),
        ),
        BackupTable(
            "expenses",
            listOf(
                "id", "created_at", "category", "amount_cents", "discount_cents", "charge_cents", "account_id",
                "account_name", "channel_id", "channel_name", "note",
            ),
            setOf("amount_cents", "discount_cents", "charge_cents", "account_id", "channel_id"),
        ),
        BackupTable(
            "courier_payouts",
            listOf(
                "id", "created_at", "method", "amount_cents", "charge_cents", "discount_cents", "delivery_charge_cents",
                "service_fee_cents", "service_fee_mode", "service_fee_rate_bps", "expected_cents", "payout_ref", "account_id",
                "account_name", "channel_id", "channel_name", "note",
            ),
            setOf("amount_cents", "charge_cents", "discount_cents", "delivery_charge_cents", "service_fee_cents", "service_fee_rate_bps", "expected_cents", "account_id", "channel_id"),
        ),
        BackupTable("expense_categories", listOf("id", "name", "position"), setOf("id", "position")),
        BackupTable("accounts", listOf("id", "name", "opening_cents", "created_at"), setOf("id", "opening_cents")),
        BackupTable("channels", listOf("id", "account_id", "name", "created_at"), setOf("id", "account_id")),
        BackupTable(
            "transfers",
            listOf(
                "id", "created_at", "from_account_id", "from_account_name", "to_account_id", "to_account_name",
                "channel_id", "channel_name", "amount_cents", "discount_cents", "charge_cents", "note",
            ),
            setOf(
                "from_account_id", "to_account_id", "channel_id", "amount_cents", "discount_cents", "charge_cents",
            ),
        ),
        BackupTable("delivery_methods", listOf("id", "name", "position"), setOf("id", "position")),
        BackupTable(
            "other_payments",
            listOf("id", "created_at", "direction", "amount_cents", "charge_cents", "account_id", "account_name", "channel_id", "channel_name", "note"),
            setOf("amount_cents", "charge_cents", "account_id", "channel_id"),
        ),
        // Day close is gone from the app, but an older shop still holds these
        // rows: a backup carries them so a restore never silently loses history.
        BackupTable(
            "day_closes",
            listOf("id", "closed_on", "account_name", "expected_cents", "counted_cents", "difference_cents", "note", "created_at"),
            setOf("expected_cents", "counted_cents", "difference_cents"),
        ),
    )

    /* --------------------------------------------------------------- mapping */

    private fun Cursor.toProduct(): Product = Product(
        id = int("id"),
        name = text("name"),
        sku = text("sku"),
        category = text("category"),
        priceCents = long("price_cents"),
        costCents = long("cost_cents"),
        stock = int("stock"),
        lowStock = int("low_stock"),
        active = int("active") != 0,
        createdAt = text("created_at"),
        imageUri = text("image_uri"),
    )

    private fun Cursor.toCustomer(): Customer = Customer(
        id = int("id"),
        name = text("name"),
        phone = text("phone"),
        address = text("address"),
        note = text("note"),
        createdAt = text("created_at"),
    )

    private fun Cursor.toSupplier(): Supplier = Supplier(
        id = int("id"),
        name = text("name"),
        phone = text("phone"),
        address = text("address"),
        note = text("note"),
        createdAt = text("created_at"),
    )

    private fun Cursor.toSale(): Sale {
        val orderNo = intOrNull("order_no")
        val resolved = textOrNull("resolved_name")
        val total = long("total_cents")
        val advance = long("advance_cents")
        val cod = long("cod_cents")
        return Sale(
            id = text("id"),
            orderNo = orderNo,
            orderLabel = orderLabel(orderNo, orderPrefix),
            createdAt = text("created_at"),
            customerId = intOrNull("customer_id"),
            customerName = (resolved ?: text("customer_name")).ifBlank { null },
            customerPhone = text("customer_phone"),
            customerAddress = text("customer_address"),
            deliveryMethod = text("delivery_method"),
            deliveryGroup = text("delivery_group"),
            paymentMethod = text("payment_method").ifBlank { "cash" },
            accountId = intOrNull("account_id"),
            accountName = text("account_name"),
            channelName = text("channel_name"),
            subtotalCents = long("subtotal_cents"),
            discountCents = long("discount_cents"),
            deliveryChargeCents = long("delivery_charge_cents"),
            extraChargeCents = longOrNull("extra_charge_cents") ?: 0,
            chargeCents = long("charge_cents"),
            totalCents = total,
            advanceCents = advance,
            codCents = cod,
            dueCents = maxOf(0, total - advance - cod),
            costCents = long("cost_cents"),
            note = text("note"),
            payoutId = textOrNull("payout_id"),
            payoutRef = textOrNull("payout_ref").orEmpty(),
            trackingId = textOrNull("tracking_id").orEmpty(),
            selfPickupPartner = selfPickupPartner,
            reversedAt = textOrNull("reversed_at"),
            reversalKind = text("reversal_kind"),
            reversalNote = text("reversal_note"),
            deliveryStatus = DeliveryStatus.fromKey(text("delivery_status")),
        )
    }

    private fun Cursor.toSaleItem(): SaleItem = SaleItem(
        productId = intOrNull("product_id"),
        variantId = intOrNull("variant_id"),
        variantLabel = text("variant_label"),
        name = text("name"),
        qty = int("qty"),
        unitPriceCents = long("unit_price_cents"),
        unitCostCents = long("unit_cost_cents"),
        lineTotalCents = long("line_total_cents"),
    )

    private fun Cursor.toPayment(): Payment = Payment(
        id = text("id"),
        saleId = textOrNull("sale_id").orEmpty(),
        amountCents = long("amount_cents"),
        method = text("method").ifBlank { "cash" },
        chargeCents = long("charge_cents"),
        accountName = text("account_name"),
        channelName = text("channel_name"),
        note = text("note"),
        createdAt = text("created_at"),
    )

    private fun Cursor.toPurchase(): Purchase = Purchase(
        id = text("id"),
        createdAt = text("created_at"),
        supplierId = intOrNull("supplier_id"),
        supplierName = text("supplier_name"),
        totalCents = long("total_cents"),
        paidCents = long("paid_cents"),
        dueCents = maxOf(0, long("total_cents") - long("paid_cents")),
        discountCents = long("discount_cents"),
        chargeCents = long("charge_cents"),
        accountName = text("account_name"),
        channelName = text("channel_name"),
        note = text("note"),
        proofPath = textOrNull("proof_path").orEmpty(),
    )

    private fun Cursor.toPurchaseItem(): PurchaseItem = PurchaseItem(
        productId = intOrNull("product_id"),
        name = text("name"),
        qty = int("qty"),
        unitCostCents = long("unit_cost_cents"),
        lineTotalCents = long("line_total_cents"),
    )

    private fun Cursor.toExpense(): Expense = Expense(
        id = text("id"),
        createdAt = text("created_at"),
        category = text("category"),
        amountCents = long("amount_cents"),
        discountCents = long("discount_cents"),
        chargeCents = long("charge_cents"),
        accountName = text("account_name"),
        channelName = text("channel_name"),
        note = text("note"),
        proofPath = textOrNull("proof_path").orEmpty(),
    )

    private fun Cursor.toMovement(): Movement = Movement(
        id = long("id"),
        qtyDelta = int("qty_delta"),
        reason = text("reason"),
        unitCostCents = longOrNull("unit_cost_cents"),
        supplier = text("supplier"),
        note = text("note"),
        createdAt = text("created_at"),
    )

    companion object {
        const val DAY_MS = 86_400_000L
        private const val SHOP_OFFSET_MS = 6 * 60 * 60 * 1000L

        private fun nowMs(): Long = System.currentTimeMillis()

        private fun isoAt(epochMs: Long): String =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                .withZone(ZoneOffset.UTC)
                .format(Instant.ofEpochMilli(epochMs))

        private fun nowIso(): String = isoAt(nowMs())

        private fun parseMillis(iso: String): Long? =
            runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()

        private fun shopDayKey(epochMs: Long): String =
            Instant.ofEpochMilli(epochMs + SHOP_OFFSET_MS).atZone(ZoneOffset.UTC).toLocalDate().toString()

        private fun startOfShopDay(epochMs: Long): Long {
            val local = Instant.ofEpochMilli(epochMs + SHOP_OFFSET_MS).atZone(ZoneOffset.UTC)
            return local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() - SHOP_OFFSET_MS
        }
    }
}

/* ------------------------------------------------------------------ cursors */

/** Android's rawQuery always wants an argument array; most of our queries have none. */
private fun SQLiteDatabase.rawQuery(sql: String): Cursor = rawQuery(sql, null)

private fun orderLabel(no: Int?, prefix: String = "ORD"): String {
    val clean = prefix.trim().uppercase().filter { it.isLetterOrDigit() }.take(6).ifBlank { "ORD" }
    return if (no == null || no == 0) clean else "$clean-" + no.toString().padStart(2, '0')
}

private inline fun <T> Cursor.rows(block: (Cursor) -> T): List<T> = use { cursor ->
    val result = ArrayList<T>(cursor.count.coerceAtLeast(0))
    while (cursor.moveToNext()) result += block(cursor)
    result
}

private fun Cursor.index(column: String): Int = getColumnIndexOrThrow(column)

private fun Cursor.text(column: String): String = getString(index(column)) ?: ""

private fun Cursor.textOrNull(column: String): String? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getString(index)?.takeIf { it.isNotBlank() }
}

private fun Cursor.long(column: String): Long = getLong(index(column))

private fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getLong(index)
}

private fun Cursor.int(column: String): Int = getInt(index(column))

private fun Cursor.intOrNull(column: String): Int? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getInt(index)
}
