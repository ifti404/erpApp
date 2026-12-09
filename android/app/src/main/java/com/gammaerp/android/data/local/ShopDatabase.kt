package com.gammaerp.android.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The whole shop lives in this file on the phone. The schema mirrors the D1
 * database the web app uses, so an existing JSON backup can be imported and
 * every number keeps the same meaning.
 *
 * Version 8 adds the extra charge, payout references and the setup flags while
 * keeping every existing total byte-identical.
 *
 * Version 9 adds the sync outbox. Triggers record every changed row, so the
 * existing write paths stay untouched and an offline phone can replay them
 * later. Nothing about the money columns changes.
 *
 * Version 10 adds the courier tracking number on an order and the payment proof
 * file names on purchases and expenses.
 *
 * Version 11 adds outside payments. Version 12 retires day closes from sync:
 * the screen is gone, so its triggers and queued rows are removed while the
 * table itself stays readable and backed up.
 *
 * Version 13 gives every delivery method a group (Courier, Pickup, Home delivery,
 * Other) and snapshots the group onto each order. It also adds the local tables a
 * sync needs: conflicts to choose between, and which files have been uploaded.
 *
 * Version 14 links a payment to the order whose due it settled, so a credit
 * payment no longer has to be recognised by the text of its note.
 */
@Singleton
class ShopDatabase @Inject constructor(
    @ApplicationContext context: Context,
) : SQLiteOpenHelper(context, NAME, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(false)
    }

    override fun onCreate(db: SQLiteDatabase) {
        STATEMENTS.forEach(db::execSQL)
        db.execSQL(ACTIVITY_LOG)
        db.execSQL(DAY_CLOSES)
        db.execSQL(OTHER_PAYMENTS_TABLE)
        db.execSQL(SYNC_CONFLICTS)
        db.execSQL(SYNC_UPLOADS)
        createSyncObjects(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            WALLET_STATEMENTS.forEach(db::execSQL)
            COLUMNS_V2.forEach { (table, columns) ->
                columns.forEach { column ->
                    // A column may already exist when the user upgraded twice.
                    runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") }
                }
            }
        }
        if (oldVersion < 3) {
            COLUMNS_V3.forEach { (table, columns) ->
                columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } }
            }
        }
        if (oldVersion < 4) {
            migrateIds(db, "sales", "ORD", listOf("sale_items" to "sale_id"), useOrderNo = true)
            migrateIds(db, "purchases", "PUR", listOf("purchase_items" to "purchase_id"))
            migrateIds(db, "expenses", "EXP")
            migrateIds(db, "payments", "PIN")
            migrateIds(db, "supplier_payments", "POU")
            migrateIds(db, "transfers", "TRN")
            migrateIds(db, "courier_payouts", "CPY", listOf("sales" to "payout_id"))
            val maxOrder = db.rawQuery("SELECT COALESCE(MAX(order_no), 0) FROM sales", null).use { it.moveToFirst(); it.getInt(0) }
            db.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES ('order_seq', ?)", arrayOf(maxOrder.toString()))
        }
        if (oldVersion < 6) {
            db.execSQL(ACTIVITY_LOG)
        }
        if (oldVersion < 7) {
            db.execSQL(DAY_CLOSES)
        }
        if (oldVersion < 5) {
            COLUMNS_V5.forEach { (table, columns) -> columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } } }
            STATEMENTS.filter { it.contains("product_variants") }.forEach(db::execSQL)
            migrateIds(db, "sales", "ORD", listOf("sale_items" to "sale_id"), useOrderNo = true, width = 2)
            migrateIds(db, "purchases", "PUR", listOf("purchase_items" to "purchase_id"), width = 2)
            migrateIds(db, "expenses", "EXP", width = 2)
            migrateIds(db, "payments", "PIN", width = 2)
            migrateIds(db, "supplier_payments", "POU", width = 2)
            migrateIds(db, "transfers", "TRN", width = 2)
            migrateIds(db, "courier_payouts", "PAY", listOf("sales" to "payout_id"), width = 2)
        }
        if (oldVersion < 8) {
            COLUMNS_V8.forEach { (table, columns) ->
                columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } }
            }
            db.execSQL(EXPENSE_CATEGORIES_TABLE)
            // An existing shop keeps the categories it was already using; only a
            // brand-new shop starts empty and fills them in during setup.
            LEGACY_EXPENSE_CATEGORIES.forEachIndexed { index, name ->
                db.execSQL(
                    "INSERT INTO expense_categories (name, position) VALUES (?, ?)",
                    arrayOf<Any?>(name, index),
                )
            }
        }
        if (oldVersion < 9) {
            createSyncObjects(db)
            // A shop that has been in use has rows the server has never seen; the
            // first sync uploads them from the live table, so nothing is lost.
        }
        if (oldVersion < 10) {
            COLUMNS_V10.forEach { (table, columns) ->
                columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } }
            }
        }
        if (oldVersion < 11) {
            db.execSQL(OTHER_PAYMENTS_TABLE)
            createSyncObjects(db)
        }
        if (oldVersion < 12) {
            // Day close no longer exists as a screen: stop queueing a table that
            // nothing writes, and drop the triggers that would still do it.
            listOf("ai", "au", "ad").forEach { kind ->
                db.execSQL("DROP TRIGGER IF EXISTS sync_${kind}_day_closes")
            }
            runCatching { db.execSQL("DELETE FROM sync_outbox WHERE table_name = 'day_closes'") }
        }
        if (oldVersion < 14) {
            COLUMNS_V14.forEach { (table, columns) ->
                columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } }
            }
        }
        if (oldVersion < 13) {
            COLUMNS_V13.forEach { (table, columns) ->
                columns.forEach { column -> runCatching { db.execSQL("ALTER TABLE $table ADD COLUMN $column") } }
            }
            db.execSQL(SYNC_CONFLICTS)
            db.execSQL(SYNC_UPLOADS)
            // The row above is a courier unless it is the saved pickup name: that is
            // the only meaning an older shop ever gave its delivery methods.
            // A hand-made or very old file may not have a settings table yet.
            val pickup = runCatching {
                db.rawQuery(
                    "SELECT value FROM settings WHERE key = 'self_pickup_partner'",
                    null,
                ).use { if (it.moveToFirst()) it.getString(0).orEmpty().ifBlank { "Self Pickup" } else "Self Pickup" }
            }.getOrDefault("Self Pickup")
            // A hand-made file may be missing either table, so neither backfill may
            // stop the upgrade; the column defaults keep those shops working.
            runCatching {
                db.execSQL(
                    "UPDATE delivery_methods SET group_name = 'Pickup' WHERE name = ? COLLATE NOCASE",
                    arrayOf<Any?>(pickup),
                )
            }
            runCatching {
                db.execSQL(
                    "UPDATE sales SET delivery_group = COALESCE(" +
                        "(SELECT dm.group_name FROM delivery_methods dm WHERE dm.name = sales.delivery_method COLLATE NOCASE), " +
                        "CASE WHEN sales.delivery_method = '' THEN '' ELSE 'Courier' END)",
                )
            }
        }
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) db.enableWriteAheadLogging()
    }

    companion object {
        const val NAME = "gammaerp.db"
        const val VERSION = 14

        /**
         * Everything the two phones share. Each entry is a table and the column
         * that identifies a row; the sync engine sends whole rows as JSON.
         * `activity_log` stays local: it is one phone's history, not shop data.
         */
        val SYNC_TABLES: List<Pair<String, String>> = listOf(
            "settings" to "key",
            "products" to "id",
            "product_variants" to "id",
            "customers" to "id",
            "suppliers" to "id",
            "sales" to "id",
            "sale_items" to "id",
            "payments" to "id",
            "stock_movements" to "id",
            "purchases" to "id",
            "purchase_items" to "id",
            "supplier_payments" to "id",
            "expenses" to "id",
            "courier_payouts" to "id",
            "accounts" to "id",
            "channels" to "id",
            "transfers" to "id",
            "delivery_methods" to "id",
            "expense_categories" to "id",
            "other_payments" to "id",
        )

        /**
         * Settings keys that belong to the shop rather than to this phone. The
         * app lock, the sync session and the device index are never uploaded.
         */
        val SYNCED_SETTINGS = listOf(
            "shop_name",
            "owner_name",
            "order_prefix",
            "self_pickup_partner",
            "setup_done",
            "order_seq",
        )

        /** Kept on this phone only: which number this phone is, and where it mints ids. */
        const val DEVICE_INDEX_KEY = "device_index"

        private const val SYNC_OUTBOX =
            """CREATE TABLE IF NOT EXISTS sync_outbox (
                 table_name TEXT NOT NULL,
                 row_id TEXT NOT NULL,
                 op TEXT NOT NULL,
                 changed_at TEXT NOT NULL,
                 PRIMARY KEY (table_name, row_id)
               )"""

        private const val SYNC_VERSIONS =
            """CREATE TABLE IF NOT EXISTS sync_versions (
                 table_name TEXT NOT NULL,
                 row_id TEXT NOT NULL,
                 updated_at TEXT NOT NULL,
                 PRIMARY KEY (table_name, row_id)
               )"""

        /** Has one row while remote rows are being written, so triggers stay quiet. */
        private const val SYNC_SUPPRESS =
            """CREATE TABLE IF NOT EXISTS sync_suppress (id INTEGER PRIMARY KEY)"""

        /**
         * The outbox is filled by triggers, which is why no existing insert, update
         * or delete in LocalStore had to change. A row is stored once per table and
         * id: a later change replaces the earlier entry and its timestamp.
         */
        private fun createSyncObjects(db: SQLiteDatabase) {
            db.execSQL(SYNC_OUTBOX)
            db.execSQL(SYNC_VERSIONS)
            db.execSQL(SYNC_SUPPRESS)
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_sync_versions_updated ON sync_versions (updated_at)")
            // A very old or hand-made file may not hold every table yet, and a
            // trigger cannot be created on a table that is missing.
            val present = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                val names = HashSet<String>()
                while (cursor.moveToNext()) names += cursor.getString(0)
                names
            }
            SYNC_TABLES.forEach { (table, pk) ->
                if (table !in present) return@forEach
                val inserted = if (table == "settings") settingFilter("NEW") else ""
                val removed = if (table == "settings") settingFilter("OLD") else ""
                db.execSQL(
                    """CREATE TRIGGER IF NOT EXISTS sync_ai_$table AFTER INSERT ON $table
                       WHEN NOT EXISTS (SELECT 1 FROM sync_suppress)$inserted
                       BEGIN
                         INSERT OR REPLACE INTO sync_outbox (table_name, row_id, op, changed_at)
                         VALUES ('$table', NEW.$pk, 'UPSERT', strftime('%Y-%m-%dT%H:%M:%fZ','now'));
                       END""",
                )
                db.execSQL(
                    """CREATE TRIGGER IF NOT EXISTS sync_au_$table AFTER UPDATE ON $table
                       WHEN NOT EXISTS (SELECT 1 FROM sync_suppress)$inserted
                       BEGIN
                         INSERT OR REPLACE INTO sync_outbox (table_name, row_id, op, changed_at)
                         VALUES ('$table', NEW.$pk, 'UPSERT', strftime('%Y-%m-%dT%H:%M:%fZ','now'));
                       END""",
                )
                db.execSQL(
                    """CREATE TRIGGER IF NOT EXISTS sync_ad_$table AFTER DELETE ON $table
                       WHEN NOT EXISTS (SELECT 1 FROM sync_suppress)$removed
                       BEGIN
                         INSERT OR REPLACE INTO sync_outbox (table_name, row_id, op, changed_at)
                         VALUES ('$table', OLD.$pk, 'DELETE', strftime('%Y-%m-%dT%H:%M:%fZ','now'));
                       END""",
                )
            }
        }

        private fun settingFilter(prefix: String): String =
            " AND $prefix.key IN (" + SYNCED_SETTINGS.joinToString(", ") { "'$it'" } + ")"

        /** A shop starts with no partners and no categories: the setup wizard fills them. */
        private const val EXPENSE_CATEGORIES_TABLE =
            """CREATE TABLE IF NOT EXISTS expense_categories (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 position INTEGER NOT NULL DEFAULT 0
               )"""

        /** What version 7 already used, carried into the new table so shops keep working. */
        private val LEGACY_EXPENSE_CATEGORIES = listOf(
            "Rent",
            "Transport",
            "Packaging",
            "Utilities",
            "Salary",
            "Marketing",
            "Other",
        )

        /** Version 10: the courier tracking number and the payment proof files. */
        private val COLUMNS_V10 = listOf(
            "sales" to listOf("tracking_id TEXT NOT NULL DEFAULT ''"),
            "purchases" to listOf("proof_path TEXT NOT NULL DEFAULT ''"),
            "expenses" to listOf("proof_path TEXT NOT NULL DEFAULT ''"),
        )

        /** Version 14: a payment records the order whose due it cleared. */
        private val COLUMNS_V14 = listOf(
            "payments" to listOf("sale_id TEXT NOT NULL DEFAULT ''"),
        )

        /** Version 13: a group on each delivery method, snapshotted onto each order. */
        private val COLUMNS_V13 = listOf(
            "delivery_methods" to listOf("group_name TEXT NOT NULL DEFAULT 'Courier'"),
            "sales" to listOf("delivery_group TEXT NOT NULL DEFAULT ''"),
        )

        /**
         * Local only, never uploaded: the conflicts waiting for the owner to pick a
         * winner, and which photos and proofs this phone has already uploaded.
         */
        private const val SYNC_CONFLICTS =
            """CREATE TABLE IF NOT EXISTS sync_conflicts (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 table_name TEXT NOT NULL,
                 row_id TEXT NOT NULL,
                 local_at TEXT NOT NULL DEFAULT '',
                 remote_at TEXT NOT NULL DEFAULT '',
                 remote_deleted INTEGER NOT NULL DEFAULT 0,
                 remote_data TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )"""

        private const val SYNC_UPLOADS =
            """CREATE TABLE IF NOT EXISTS sync_files (
                 name TEXT PRIMARY KEY,
                 uploaded_at TEXT NOT NULL
               )"""

        /** Version 8: a separate sale charge and the courier payout reference. */
        private val COLUMNS_V8 = listOf(
            "sales" to listOf(
                "extra_charge_cents INTEGER NOT NULL DEFAULT 0",
                "payout_ref TEXT NOT NULL DEFAULT ''",
            ),
            "courier_payouts" to listOf("payout_ref TEXT NOT NULL DEFAULT ''"),
        )

        /** One saved cash count per day, used by the day close screen. */
        private const val OTHER_PAYMENTS_TABLE =
            """CREATE TABLE IF NOT EXISTS other_payments (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 direction TEXT NOT NULL DEFAULT 'IN',
                 amount_cents INTEGER NOT NULL,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT ''
               )"""

        private const val DAY_CLOSES =
            """CREATE TABLE IF NOT EXISTS day_closes (
                 id TEXT PRIMARY KEY,
                 closed_on TEXT NOT NULL,
                 account_name TEXT NOT NULL DEFAULT '',
                 expected_cents INTEGER NOT NULL DEFAULT 0,
                 counted_cents INTEGER NOT NULL DEFAULT 0,
                 difference_cents INTEGER NOT NULL DEFAULT 0,
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )"""

        /** Append-only record of what changed, so a disputed number can be traced. */
        private const val ACTIVITY_LOG =
            """CREATE TABLE IF NOT EXISTS activity_log (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 created_at TEXT NOT NULL,
                 action TEXT NOT NULL,
                 entity TEXT NOT NULL DEFAULT '',
                 entity_id TEXT NOT NULL DEFAULT '',
                 detail TEXT NOT NULL DEFAULT ''
               )"""

        private val COLUMNS_V5 = listOf(
            "sales" to listOf("delivery_status TEXT NOT NULL DEFAULT 'PENDING'"),
            "products" to listOf("image_uri TEXT NOT NULL DEFAULT ''"),
            "sale_items" to listOf("variant_id INTEGER", "variant_label TEXT NOT NULL DEFAULT ''"),
        )

        private val COLUMNS_V3 = listOf(
            "sales" to listOf("delivery_charge_cents INTEGER NOT NULL DEFAULT 0"),
            "courier_payouts" to listOf(
                "delivery_charge_cents INTEGER NOT NULL DEFAULT 0",
                "service_fee_cents INTEGER NOT NULL DEFAULT 0",
                "service_fee_mode TEXT NOT NULL DEFAULT 'FIXED'",
                "service_fee_rate_bps INTEGER NOT NULL DEFAULT 0",
                "expected_cents INTEGER NOT NULL DEFAULT 0",
            ),
        )

        /** Columns added in version 2, applied to databases created by version 1. */
        private val COLUMNS_V2 = listOf(
            "sales" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "charge_cents INTEGER NOT NULL DEFAULT 0",
            ),
            "payments" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "charge_cents INTEGER NOT NULL DEFAULT 0",
            ),
            "supplier_payments" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "charge_cents INTEGER NOT NULL DEFAULT 0",
            ),
            "purchases" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "discount_cents INTEGER NOT NULL DEFAULT 0",
                "charge_cents INTEGER NOT NULL DEFAULT 0",
            ),
            "expenses" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "discount_cents INTEGER NOT NULL DEFAULT 0",
                "charge_cents INTEGER NOT NULL DEFAULT 0",
            ),
            "courier_payouts" to listOf(
                "account_id INTEGER",
                "account_name TEXT NOT NULL DEFAULT ''",
                "channel_id INTEGER",
                "channel_name TEXT NOT NULL DEFAULT ''",
                "discount_cents INTEGER NOT NULL DEFAULT 0",
            ),
        )

        private val WALLET_STATEMENTS = listOf(
            """CREATE TABLE IF NOT EXISTS accounts (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 opening_cents INTEGER NOT NULL DEFAULT 0,
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS channels (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 account_id INTEGER NOT NULL,
                 name TEXT NOT NULL,
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS transfers (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 from_account_id INTEGER,
                 from_account_name TEXT NOT NULL DEFAULT '',
                 to_account_id INTEGER,
                 to_account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 amount_cents INTEGER NOT NULL DEFAULT 0,
                 discount_cents INTEGER NOT NULL DEFAULT 0,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 note TEXT NOT NULL DEFAULT ''
               )""",
            """CREATE TABLE IF NOT EXISTS delivery_methods (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 position INTEGER NOT NULL DEFAULT 0,
                 group_name TEXT NOT NULL DEFAULT 'Courier'
               )""",
            "CREATE INDEX IF NOT EXISTS idx_channels_account ON channels (account_id)",
            "CREATE INDEX IF NOT EXISTS idx_transfers_created ON transfers (created_at)",
            """CREATE TABLE IF NOT EXISTS product_variants (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 product_id INTEGER NOT NULL,
                 label TEXT NOT NULL DEFAULT '',
                 sku TEXT NOT NULL DEFAULT '',
                 stock INTEGER NOT NULL DEFAULT 0,
                 attributes TEXT NOT NULL DEFAULT ''
               )""",
        )

        private val STATEMENTS = listOf(
            """CREATE TABLE IF NOT EXISTS settings (
                 key TEXT PRIMARY KEY,
                 value TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS products (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 sku TEXT NOT NULL DEFAULT '',
                 category TEXT NOT NULL DEFAULT '',
                 price_cents INTEGER NOT NULL DEFAULT 0,
                 cost_cents INTEGER NOT NULL DEFAULT 0,
                 stock INTEGER NOT NULL DEFAULT 0,
                 low_stock INTEGER NOT NULL DEFAULT 5,
                 active INTEGER NOT NULL DEFAULT 1,
                 image_uri TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS customers (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 phone TEXT NOT NULL DEFAULT '',
                 address TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS suppliers (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 name TEXT NOT NULL,
                 phone TEXT NOT NULL DEFAULT '',
                 address TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS sales (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 order_no INTEGER,
                 customer_id INTEGER,
                 customer_name TEXT NOT NULL DEFAULT '',
                 customer_phone TEXT NOT NULL DEFAULT '',
                 customer_address TEXT NOT NULL DEFAULT '',
                 delivery_method TEXT NOT NULL DEFAULT '',
                 payment_method TEXT NOT NULL DEFAULT 'cash',
                 subtotal_cents INTEGER NOT NULL DEFAULT 0,
                 discount_cents INTEGER NOT NULL DEFAULT 0,
                 delivery_charge_cents INTEGER NOT NULL DEFAULT 0,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 total_cents INTEGER NOT NULL DEFAULT 0,
                 advance_cents INTEGER NOT NULL DEFAULT 0,
                 cod_cents INTEGER NOT NULL DEFAULT 0,
                 cost_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 reversed_at TEXT,
                 reversal_kind TEXT NOT NULL DEFAULT '',
                 reversal_note TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 extra_charge_cents INTEGER NOT NULL DEFAULT 0,
                 payout_ref TEXT NOT NULL DEFAULT '',
                 tracking_id TEXT NOT NULL DEFAULT '',
                 payout_id TEXT
                 ,delivery_status TEXT NOT NULL DEFAULT 'PENDING'
                 ,delivery_group TEXT NOT NULL DEFAULT ''
               )""",
            """CREATE TABLE IF NOT EXISTS sale_items (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 sale_id TEXT NOT NULL,
                 product_id INTEGER,
                 variant_id INTEGER,
                 variant_label TEXT NOT NULL DEFAULT '',
                 name TEXT NOT NULL,
                 qty INTEGER NOT NULL,
                 unit_price_cents INTEGER NOT NULL,
                 unit_cost_cents INTEGER NOT NULL DEFAULT 0,
                 line_total_cents INTEGER NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS payments (
                 id TEXT PRIMARY KEY,
                 customer_id INTEGER NOT NULL,
                 sale_id TEXT NOT NULL DEFAULT '',
                 amount_cents INTEGER NOT NULL,
                 method TEXT NOT NULL DEFAULT 'cash',
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS stock_movements (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 product_id INTEGER NOT NULL,
                 qty_delta INTEGER NOT NULL,
                 reason TEXT NOT NULL,
                 unit_cost_cents INTEGER,
                 supplier TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS purchases (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 supplier_id INTEGER,
                 supplier_name TEXT NOT NULL DEFAULT '',
                 total_cents INTEGER NOT NULL DEFAULT 0,
                 paid_cents INTEGER NOT NULL DEFAULT 0,
                 discount_cents INTEGER NOT NULL DEFAULT 0,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 proof_path TEXT NOT NULL DEFAULT ''
               )""",
            """CREATE TABLE IF NOT EXISTS purchase_items (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 purchase_id TEXT NOT NULL,
                 product_id INTEGER,
                 name TEXT NOT NULL,
                 qty INTEGER NOT NULL,
                 unit_cost_cents INTEGER NOT NULL DEFAULT 0,
                 line_total_cents INTEGER NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS supplier_payments (
                 id TEXT PRIMARY KEY,
                 supplier_id INTEGER NOT NULL,
                 amount_cents INTEGER NOT NULL,
                 method TEXT NOT NULL DEFAULT 'cash',
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 created_at TEXT NOT NULL
               )""",
            """CREATE TABLE IF NOT EXISTS expenses (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 category TEXT NOT NULL,
                 amount_cents INTEGER NOT NULL,
                 discount_cents INTEGER NOT NULL DEFAULT 0,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT '',
                 proof_path TEXT NOT NULL DEFAULT ''
               )""",
            """CREATE TABLE IF NOT EXISTS courier_payouts (
                 id TEXT PRIMARY KEY,
                 created_at TEXT NOT NULL,
                 method TEXT NOT NULL,
                 amount_cents INTEGER NOT NULL DEFAULT 0,
                 charge_cents INTEGER NOT NULL DEFAULT 0,
                 discount_cents INTEGER NOT NULL DEFAULT 0,
                 delivery_charge_cents INTEGER NOT NULL DEFAULT 0,
                 service_fee_cents INTEGER NOT NULL DEFAULT 0,
                 service_fee_mode TEXT NOT NULL DEFAULT 'FIXED',
                 service_fee_rate_bps INTEGER NOT NULL DEFAULT 0,
                 expected_cents INTEGER NOT NULL DEFAULT 0,
                 payout_ref TEXT NOT NULL DEFAULT '',
                 account_id INTEGER,
                 account_name TEXT NOT NULL DEFAULT '',
                 channel_id INTEGER,
                 channel_name TEXT NOT NULL DEFAULT '',
                 note TEXT NOT NULL DEFAULT ''
               )""",
            "CREATE INDEX IF NOT EXISTS idx_sales_created ON sales (created_at)",
            "CREATE INDEX IF NOT EXISTS idx_sales_customer ON sales (customer_id)",
            "CREATE INDEX IF NOT EXISTS idx_items_sale ON sale_items (sale_id)",
            "CREATE INDEX IF NOT EXISTS idx_payments_customer ON payments (customer_id)",
            "CREATE INDEX IF NOT EXISTS idx_movements_product ON stock_movements (product_id)",
            "CREATE INDEX IF NOT EXISTS idx_purchases_created ON purchases (created_at)",
            "CREATE INDEX IF NOT EXISTS idx_purchase_items_purchase ON purchase_items (purchase_id)",
            "CREATE INDEX IF NOT EXISTS idx_supplier_payments_supplier ON supplier_payments (supplier_id)",
            "CREATE INDEX IF NOT EXISTS idx_expenses_created ON expenses (created_at)",
            "CREATE INDEX IF NOT EXISTS idx_payouts_created ON courier_payouts (created_at)",
        ) + WALLET_STATEMENTS + listOf(EXPENSE_CATEGORIES_TABLE)

        /** Also used by the sync engine to build a full upload on first connect. */
        fun syncTables(): List<Pair<String, String>> = SYNC_TABLES
    }

    private fun migrateIds(
        db: SQLiteDatabase,
        table: String,
        prefix: String,
        references: List<Pair<String, String>> = emptyList(),
        useOrderNo: Boolean = false,
        width: Int = 6,
    ) {
        val rows = mutableListOf<Triple<String, Int?, String>>()
        db.rawQuery("SELECT id, ${if (useOrderNo) "order_no" else "NULL AS order_no"}, created_at FROM $table ORDER BY created_at ASC, id ASC", null).use { cursor ->
            while (cursor.moveToNext()) {
                rows += Triple(cursor.getString(0), if (cursor.isNull(1)) null else cursor.getInt(1), cursor.getString(2))
            }
        }
        rows.forEachIndexed { index, (oldId, orderNo, _) ->
            val sequence = orderNo?.takeIf { it > 0 } ?: index + 1
            val newId = "$prefix-${sequence.toString().padStart(width, '0')}"
            if (newId == oldId) return@forEachIndexed
            db.execSQL("UPDATE $table SET id = ?${if (useOrderNo && orderNo == null) ", order_no = ?" else ""} WHERE id = ?",
                if (useOrderNo && orderNo == null) arrayOf<Any?>(newId, sequence, oldId) else arrayOf<Any?>(newId, oldId))
            references.forEach { (child, column) ->
                db.execSQL("UPDATE $child SET $column = ? WHERE $column = ?", arrayOf<Any?>(newId, oldId))
            }
        }
    }
}
