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
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) db.enableWriteAheadLogging()
    }

    companion object {
        const val NAME = "gammaerp.db"
        const val VERSION = 8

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

        /** Version 8: a separate sale charge and the courier payout reference. */
        private val COLUMNS_V8 = listOf(
            "sales" to listOf(
                "extra_charge_cents INTEGER NOT NULL DEFAULT 0",
                "payout_ref TEXT NOT NULL DEFAULT ''",
            ),
            "courier_payouts" to listOf("payout_ref TEXT NOT NULL DEFAULT ''"),
        )

        /** One saved cash count per day, used by the day close screen. */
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
                 position INTEGER NOT NULL DEFAULT 0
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
                 payout_id TEXT
                 ,delivery_status TEXT NOT NULL DEFAULT 'PENDING'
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
                 note TEXT NOT NULL DEFAULT ''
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
                 note TEXT NOT NULL DEFAULT ''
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
