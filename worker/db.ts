export interface Env {
  DB: D1Database;
  ASSETS: Fetcher;
}

/**
 * Schema is applied with CREATE TABLE IF NOT EXISTS on the first request in each
 * isolate, so a fresh database bootstraps itself with no migration step.
 */
const STATEMENTS = [
  `CREATE TABLE IF NOT EXISTS settings (
     key TEXT PRIMARY KEY,
     value TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS users (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     email TEXT NOT NULL UNIQUE,
     name TEXT NOT NULL DEFAULT '',
     password_hash TEXT NOT NULL,
     salt TEXT NOT NULL,
     created_at TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS products (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     name TEXT NOT NULL,
     sku TEXT NOT NULL DEFAULT '',
     category TEXT NOT NULL DEFAULT '',
     price_cents INTEGER NOT NULL DEFAULT 0,
     cost_cents INTEGER NOT NULL DEFAULT 0,
     stock INTEGER NOT NULL DEFAULT 0,
     low_stock INTEGER NOT NULL DEFAULT 5,
     active INTEGER NOT NULL DEFAULT 1,
     created_at TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS customers (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     name TEXT NOT NULL,
     phone TEXT NOT NULL DEFAULT '',
     address TEXT NOT NULL DEFAULT '',
     note TEXT NOT NULL DEFAULT '',
     created_at TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS sales (
     id TEXT PRIMARY KEY,
     created_at TEXT NOT NULL,
     order_no INTEGER,
     customer_id INTEGER,
     customer_name TEXT NOT NULL DEFAULT '',
     customer_phone TEXT NOT NULL DEFAULT '',
     customer_address TEXT NOT NULL DEFAULT '',
     delivery_method TEXT NOT NULL DEFAULT '',
     payment_method TEXT NOT NULL,
     subtotal_cents INTEGER NOT NULL,
     discount_cents INTEGER NOT NULL DEFAULT 0,
     total_cents INTEGER NOT NULL,
     advance_cents INTEGER NOT NULL DEFAULT 0,
     cod_cents INTEGER NOT NULL DEFAULT 0,
     cost_cents INTEGER NOT NULL DEFAULT 0,
     reversed_at TEXT,
     reversal_kind TEXT NOT NULL DEFAULT '',
     reversal_note TEXT NOT NULL DEFAULT '',
     note TEXT NOT NULL DEFAULT '',
     payout_id TEXT,
     user_id INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS sale_items (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     sale_id TEXT NOT NULL,
     product_id INTEGER,
     name TEXT NOT NULL,
     qty INTEGER NOT NULL,
     unit_price_cents INTEGER NOT NULL,
     unit_cost_cents INTEGER NOT NULL DEFAULT 0,
     line_total_cents INTEGER NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS payments (
     id TEXT PRIMARY KEY,
     customer_id INTEGER NOT NULL,
     amount_cents INTEGER NOT NULL,
     method TEXT NOT NULL DEFAULT 'cash',
     note TEXT NOT NULL DEFAULT '',
     created_at TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS stock_movements (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     product_id INTEGER NOT NULL,
     qty_delta INTEGER NOT NULL,
     reason TEXT NOT NULL,
     unit_cost_cents INTEGER,
     supplier TEXT NOT NULL DEFAULT '',
     note TEXT NOT NULL DEFAULT '',
     created_at TEXT NOT NULL,
     user_id INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS suppliers (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     name TEXT NOT NULL,
     phone TEXT NOT NULL DEFAULT '',
     address TEXT NOT NULL DEFAULT '',
     note TEXT NOT NULL DEFAULT '',
     created_at TEXT NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS purchases (
     id TEXT PRIMARY KEY,
     created_at TEXT NOT NULL,
     supplier_id INTEGER,
     supplier_name TEXT NOT NULL DEFAULT '',
     total_cents INTEGER NOT NULL DEFAULT 0,
     paid_cents INTEGER NOT NULL DEFAULT 0,
     note TEXT NOT NULL DEFAULT '',
     user_id INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS purchase_items (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     purchase_id TEXT NOT NULL,
     product_id INTEGER,
     name TEXT NOT NULL,
     qty INTEGER NOT NULL,
     unit_cost_cents INTEGER NOT NULL DEFAULT 0,
     line_total_cents INTEGER NOT NULL
   )`,
  `CREATE TABLE IF NOT EXISTS supplier_payments (
     id TEXT PRIMARY KEY,
     supplier_id INTEGER NOT NULL,
     amount_cents INTEGER NOT NULL,
     method TEXT NOT NULL DEFAULT 'cash',
     note TEXT NOT NULL DEFAULT '',
     created_at TEXT NOT NULL,
     user_id INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS expenses (
     id TEXT PRIMARY KEY,
     created_at TEXT NOT NULL,
     category TEXT NOT NULL,
     amount_cents INTEGER NOT NULL,
     note TEXT NOT NULL DEFAULT '',
     user_id INTEGER
   )`,
  `CREATE TABLE IF NOT EXISTS courier_payouts (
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
     note TEXT NOT NULL DEFAULT '',
     user_id INTEGER
   )`,
  `CREATE INDEX IF NOT EXISTS idx_sales_created ON sales (created_at)`,
  `CREATE INDEX IF NOT EXISTS idx_sales_customer ON sales (customer_id)`,
  `CREATE INDEX IF NOT EXISTS idx_items_sale ON sale_items (sale_id)`,
  `CREATE INDEX IF NOT EXISTS idx_payments_customer ON payments (customer_id)`,
  `CREATE INDEX IF NOT EXISTS idx_movements_product ON stock_movements (product_id)`,
  `CREATE INDEX IF NOT EXISTS idx_purchases_created ON purchases (created_at)`,
  `CREATE INDEX IF NOT EXISTS idx_purchase_items_purchase ON purchase_items (purchase_id)`,
  `CREATE INDEX IF NOT EXISTS idx_supplier_payments_supplier ON supplier_payments (supplier_id)`,
  `CREATE INDEX IF NOT EXISTS idx_expenses_created ON expenses (created_at)`,
  `CREATE INDEX IF NOT EXISTS idx_payouts_created ON courier_payouts (created_at)`,
];

/**
 * Databases created before these columns existed are upgraded in place. Each
 * statement is applied on its own because SQLite has no IF NOT EXISTS for
 * ADD COLUMN and a duplicate column error is the expected "already done" case.
 */
const MIGRATIONS = [
  `ALTER TABLE sales ADD COLUMN order_no INTEGER`,
  `ALTER TABLE sales ADD COLUMN customer_name TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN customer_phone TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN customer_address TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN delivery_method TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN advance_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE sales ADD COLUMN cod_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE products ADD COLUMN sku TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN payout_id TEXT`,
  `ALTER TABLE sales ADD COLUMN reversed_at TEXT`,
  `ALTER TABLE sales ADD COLUMN reversal_kind TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE sales ADD COLUMN reversal_note TEXT NOT NULL DEFAULT ''`,
  `ALTER TABLE courier_payouts ADD COLUMN discount_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE courier_payouts ADD COLUMN delivery_charge_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE courier_payouts ADD COLUMN service_fee_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE courier_payouts ADD COLUMN service_fee_mode TEXT NOT NULL DEFAULT 'FIXED'`,
  `ALTER TABLE courier_payouts ADD COLUMN service_fee_rate_bps INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE courier_payouts ADD COLUMN expected_cents INTEGER NOT NULL DEFAULT 0`,
  `ALTER TABLE courier_payouts ADD COLUMN payout_ref TEXT NOT NULL DEFAULT ''`,
];

let schemaReady: Promise<void> | null = null;

export function ensureSchema(db: D1Database): Promise<void> {
  if (!schemaReady) {
    schemaReady = db
      .batch(STATEMENTS.map((sql) => db.prepare(sql)))
      .then(async () => {
        for (const sql of MIGRATIONS) {
          try {
            await db.prepare(sql).run();
          } catch {
            // Column already exists on this database.
          }
        }
      })
      .catch((error) => {
        schemaReady = null;
        throw error;
      });
  }
  return schemaReady;
}

export async function getSetting(db: D1Database, key: string): Promise<string | null> {
  const row = await db.prepare('SELECT value FROM settings WHERE key = ?').bind(key).first<{ value: string }>();
  return row?.value ?? null;
}

export async function setSetting(db: D1Database, key: string, value: string): Promise<void> {
  await db
    .prepare('INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value')
    .bind(key, value)
    .run();
}

/** Session signing key lives in the database so no secret has to be configured. */
export async function sessionKey(db: D1Database): Promise<string> {
  const existing = await getSetting(db, 'session_key');
  if (existing) return existing;
  const key = randomHex(32);
  await setSetting(db, 'session_key', key);
  return key;
}

/**
 * Allocates the next order number atomically. Called once per new sale; gaps
 * only appear if the insert itself fails afterwards.
 */
export async function nextOrderNo(db: D1Database): Promise<number> {
  const row = await db
    .prepare(
      `INSERT INTO settings (key, value) VALUES ('order_seq', '1')
       ON CONFLICT(key) DO UPDATE SET value = CAST(CAST(value AS INTEGER) + 1 AS TEXT)
       RETURNING value`,
    )
    .first<{ value: string }>();
  const parsed = Number.parseInt(row?.value ?? '1', 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 1;
}

export function randomHex(bytes: number): string {
  const buf = new Uint8Array(bytes);
  crypto.getRandomValues(buf);
  return Array.from(buf)
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}
