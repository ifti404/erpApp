import {
  ensureSchema,
  getSetting,
  nextOrderNo,
  randomHex,
  sessionKey,
  setSetting,
  type Env,
} from './db';
import {
  clearSessionCookie,
  createSession,
  hashPassword,
  parseCookies,
  readSession,
  SESSION_COOKIE,
  sessionCookie,
  verifyPassword,
} from './auth';

/* ------------------------------------------------------------------ types */

interface UserRow {
  id: number;
  email: string;
  name: string;
  password_hash: string;
  salt: string;
  created_at: string;
}

interface ProductRow {
  id: number;
  name: string;
  sku: string;
  category: string;
  price_cents: number;
  cost_cents: number;
  stock: number;
  low_stock: number;
  active: number;
  created_at: string;
}

interface CustomerRow {
  id: number;
  name: string;
  phone: string;
  address: string;
  note: string;
  created_at: string;
}

interface SaleRow {
  id: string;
  created_at: string;
  order_no: number | null;
  customer_id: number | null;
  customer_name: string;
  customer_phone: string;
  customer_address: string;
  resolved_customer_name?: string | null;
  delivery_method: string;
  payment_method: string;
  subtotal_cents: number;
  discount_cents: number;
  total_cents: number;
  advance_cents: number;
  cod_cents: number;
  cost_cents: number;
  note: string;
  payout_id?: string | null;
  reversed_at?: string | null;
  reversal_kind?: string | null;
  reversal_note?: string | null;
}

interface CourierPayoutRow {
  id: string;
  created_at: string;
  method: string;
  amount_cents: number;
  charge_cents: number;
  discount_cents?: number | null;
  delivery_charge_cents?: number | null;
  service_fee_cents?: number | null;
  service_fee_mode?: string | null;
  service_fee_rate_bps?: number | null;
  expected_cents?: number | null;
  payout_ref?: string | null;
  note: string;
}

interface SupplierRow {
  id: number;
  name: string;
  phone: string;
  address: string;
  note: string;
  created_at: string;
}

interface PurchaseRow {
  id: string;
  created_at: string;
  supplier_id: number | null;
  supplier_name: string;
  total_cents: number;
  paid_cents: number;
  note: string;
}

interface PurchaseItemRow {
  id: number;
  purchase_id: string;
  product_id: number | null;
  name: string;
  qty: number;
  unit_cost_cents: number;
  line_total_cents: number;
}

interface ExpenseRow {
  id: string;
  created_at: string;
  category: string;
  amount_cents: number;
  note: string;
}

interface PaymentRow {
  id: string;
  amount_cents: number;
  method: string;
  note: string;
  created_at: string;
}

interface SaleItemRow {
  sale_id: string;
  product_id: number | null;
  name: string;
  qty: number;
  unit_price_cents: number;
  line_total_cents: number;
}

interface SaleItemView {
  productId: number | null;
  name: string;
  qty: number;
  unitPriceCents: number;
  lineTotalCents: number;
}

type PaymentMethod = 'cash' | 'transfer' | 'credit' | 'cod';

/* ---------------------------------------------------------------- helpers */

const SHOP_OFFSET_MS = 6 * 60 * 60 * 1000; // Asia/Dhaka: UTC+6, no daylight saving
const DAY_MS = 86_400_000;

/** Tables copied into a backup file, with the columns written back on restore. */
const BACKUP_TABLES: { table: string; columns: string[] }[] = [
  {
    table: 'products',
    columns: ['id', 'name', 'sku', 'category', 'price_cents', 'cost_cents', 'stock', 'low_stock', 'active', 'created_at'],
  },
  { table: 'customers', columns: ['id', 'name', 'phone', 'address', 'note', 'created_at'] },
  {
    table: 'sales',
    columns: [
      'id', 'created_at', 'order_no', 'customer_id', 'customer_name', 'customer_phone', 'customer_address',
      'delivery_method', 'payment_method', 'subtotal_cents', 'discount_cents', 'total_cents', 'advance_cents',
      'cod_cents', 'cost_cents', 'note', 'payout_id', 'user_id', 'reversed_at', 'reversal_kind', 'reversal_note',
    ],
  },
  {
    table: 'sale_items',
    columns: ['id', 'sale_id', 'product_id', 'name', 'qty', 'unit_price_cents', 'unit_cost_cents', 'line_total_cents'],
  },
  { table: 'payments', columns: ['id', 'customer_id', 'amount_cents', 'method', 'note', 'created_at'] },
  {
    table: 'stock_movements',
    columns: ['id', 'product_id', 'qty_delta', 'reason', 'unit_cost_cents', 'supplier', 'note', 'created_at', 'user_id'],
  },
  { table: 'suppliers', columns: ['id', 'name', 'phone', 'address', 'note', 'created_at'] },
  {
    table: 'purchases',
    columns: ['id', 'created_at', 'supplier_id', 'supplier_name', 'total_cents', 'paid_cents', 'note', 'user_id'],
  },
  {
    table: 'purchase_items',
    columns: ['id', 'purchase_id', 'product_id', 'name', 'qty', 'unit_cost_cents', 'line_total_cents'],
  },
  { table: 'expenses', columns: ['id', 'created_at', 'category', 'amount_cents', 'note', 'user_id'] },
  { table: 'courier_payouts', columns: ['id', 'created_at', 'method', 'amount_cents', 'charge_cents', 'discount_cents', 'delivery_charge_cents', 'service_fee_cents', 'service_fee_mode', 'service_fee_rate_bps', 'expected_cents', 'payout_ref', 'note', 'user_id'] },
  {
    table: 'supplier_payments',
    columns: ['id', 'supplier_id', 'amount_cents', 'method', 'note', 'created_at', 'user_id'],
  },
];

function json(data: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', ...headers },
  });
}

const fail = (message: string, status = 400) => json({ error: message }, status);

function text(value: unknown, max = 240): string {
  return typeof value === 'string' ? value.trim().slice(0, max) : '';
}

function integer(value: unknown, fallback = 0): number {
  if (value === null || value === undefined || value === '') return fallback;
  const n = Math.round(Number(value));
  return Number.isFinite(n) ? n : fallback;
}

function shopDayKey(date: Date): string {
  return new Date(date.getTime() + SHOP_OFFSET_MS).toISOString().slice(0, 10);
}

function startOfShopDay(date: Date): Date {
  const local = new Date(date.getTime() + SHOP_OFFSET_MS);
  return new Date(Date.UTC(local.getUTCFullYear(), local.getUTCMonth(), local.getUTCDate()) - SHOP_OFFSET_MS);
}

function mapProduct(row: ProductRow) {
  return {
    id: row.id,
    name: row.name,
    sku: row.sku ?? '',
    category: row.category,
    priceCents: row.price_cents,
    costCents: row.cost_cents,
    stock: row.stock,
    lowStock: row.low_stock,
    active: row.active,
    createdAt: row.created_at,
  };
}

function mapCustomer(row: CustomerRow) {
  return { id: row.id, name: row.name, phone: row.phone, address: row.address, note: row.note, createdAt: row.created_at };
}

/** ORD-01, ORD-02 … ORD-100 (at least two digits). */
function orderLabel(no: number | null | undefined): string {
  return no ? `ORD-${String(no).padStart(2, '0')}` : 'ORD';
}

function saleDueCents(row: { total_cents: number; advance_cents: number; cod_cents: number }): number {
  return Math.max(0, row.total_cents - row.advance_cents - row.cod_cents);
}

function mapSale(row: SaleRow) {
  return {
    id: row.id,
    orderNo: row.order_no ?? null,
    orderLabel: orderLabel(row.order_no),
    createdAt: row.created_at,
    customerId: row.customer_id,
    customerName: row.resolved_customer_name || row.customer_name || null,
    customerPhone: row.customer_phone ?? '',
    customerAddress: row.customer_address ?? '',
    deliveryMethod: row.delivery_method ?? '',
    paymentMethod: row.payment_method as PaymentMethod,
    subtotalCents: row.subtotal_cents,
    discountCents: row.discount_cents,
    totalCents: row.total_cents,
    advanceCents: row.advance_cents ?? 0,
    codCents: row.cod_cents ?? 0,
    dueCents: saleDueCents(row),
    costCents: row.cost_cents,
    note: row.note,
    payoutId: row.payout_id ?? null,
    reversedAt: row.reversed_at ?? null,
    reversalKind: row.reversal_kind ?? '',
    reversalNote: row.reversal_note ?? '',
  };
}

/** Line items for a set of sales, grouped by sale id. */
async function loadSaleItems(db: D1Database, saleIds: string[]): Promise<Map<string, SaleItemView[]>> {
  const items = new Map<string, SaleItemView[]>();
  if (saleIds.length === 0) return items;
  const placeholders = saleIds.map(() => '?').join(',');
  const rows = await db
    .prepare(`SELECT * FROM sale_items WHERE sale_id IN (${placeholders}) ORDER BY id ASC`)
    .bind(...saleIds)
    .all<SaleItemRow>();
  for (const item of rows.results ?? []) {
    const list = items.get(item.sale_id) ?? [];
    list.push({
      productId: item.product_id,
      name: item.name,
      qty: item.qty,
      unitPriceCents: item.unit_price_cents,
      lineTotalCents: item.line_total_cents,
    });
    items.set(item.sale_id, list);
  }
  return items;
}

function mapCourierPayout(row: CourierPayoutRow) {
  return {
    id: row.id,
    createdAt: row.created_at,
    method: row.method,
    amountCents: row.amount_cents,
    chargeCents: row.charge_cents,
    discountCents: row.discount_cents ?? 0,
    deliveryChargeCents: row.delivery_charge_cents ?? 0,
    serviceFeeCents: row.service_fee_cents ?? 0,
    serviceFeeMode: row.service_fee_mode ?? 'FIXED',
    serviceFeeRateBps: row.service_fee_rate_bps ?? 0,
    expectedCents: row.expected_cents ?? 0,
    payoutRef: row.payout_ref ?? '',
    note: row.note,
  };
}

function mapSupplier(row: SupplierRow) {
  return {
    id: row.id,
    name: row.name,
    phone: row.phone,
    address: row.address,
    note: row.note,
    createdAt: row.created_at,
  };
}

function mapPurchase(row: PurchaseRow, dueCents: number) {
  return {
    id: row.id,
    createdAt: row.created_at,
    supplierId: row.supplier_id,
    supplierName: row.supplier_name,
    totalCents: row.total_cents,
    paidCents: row.paid_cents,
    dueCents,
    note: row.note,
  };
}

/**
 * Later supplier payments settle the oldest unpaid purchase first, so every
 * purchase row agrees with the supplier's overall balance. Input must be
 * ordered oldest first.
 */
function allocateSupplierPayments(
  purchases: { id: string; supplier_id: number | null; total_cents: number; paid_cents: number }[],
  pools: Map<number, number>,
): Map<string, number> {
  const remaining = new Map(pools);
  const outstanding = new Map<string, number>();
  for (const purchase of purchases) {
    const due = Math.max(0, purchase.total_cents - purchase.paid_cents);
    const pool = purchase.supplier_id == null ? 0 : (remaining.get(purchase.supplier_id) ?? 0);
    const applied = Math.min(pool, due);
    if (purchase.supplier_id != null && applied > 0) remaining.set(purchase.supplier_id, pool - applied);
    outstanding.set(purchase.id, due - applied);
  }
  return outstanding;
}

function mapPurchaseItem(row: PurchaseItemRow) {
  return {
    productId: row.product_id,
    name: row.name,
    qty: row.qty,
    unitCostCents: row.unit_cost_cents,
    lineTotalCents: row.line_total_cents,
  };
}

function mapExpense(row: ExpenseRow) {
  return {
    id: row.id,
    createdAt: row.created_at,
    category: row.category,
    amountCents: row.amount_cents,
    note: row.note,
  };
}

interface Receivable {
  balanceCents: number;
  overdueCents: number;
  age0Cents: number;
  age30Cents: number;
  age60Cents: number;
  oldestDays: number | null;
}

/**
 * Payments are applied to the oldest credit sale first (FIFO), which gives an
 * overdue figure without anyone having to type due dates.
 */
function computeReceivables(
  creditSales: { customer_id: number; due_cents: number; created_at: string }[],
  payments: { customer_id: number; amount_cents: number }[],
): Map<number, Receivable> {
  const pool = new Map<number, number>();
  for (const payment of payments) {
    pool.set(payment.customer_id, (pool.get(payment.customer_id) ?? 0) + payment.amount_cents);
  }
  const result = new Map<number, Receivable>();
  const now = Date.now();
  for (const sale of creditSales) {
    const available = pool.get(sale.customer_id) ?? 0;
    const applied = Math.min(available, sale.due_cents);
    pool.set(sale.customer_id, available - applied);
    const outstanding = sale.due_cents - applied;
    const entry =
      result.get(sale.customer_id) ?? {
        balanceCents: 0,
        overdueCents: 0,
        age0Cents: 0,
        age30Cents: 0,
        age60Cents: 0,
        oldestDays: null,
      };
    entry.balanceCents += outstanding;
    if (outstanding > 0) {
      const days = Math.floor((now - new Date(sale.created_at).getTime()) / DAY_MS);
      if (days > 60) entry.age60Cents += outstanding;
      else if (days > 30) entry.age30Cents += outstanding;
      else entry.age0Cents += outstanding;
      entry.oldestDays = Math.max(entry.oldestDays ?? 0, days);
    }
    result.set(sale.customer_id, entry);
  }
  return result;
}

async function loadReceivables(db: D1Database): Promise<Map<number, Receivable>> {
  const [sales, payments] = await Promise.all([
    db
      .prepare(
        `SELECT customer_id,
                MAX(0, total_cents - advance_cents - cod_cents) AS due_cents,
                created_at
         FROM sales
         WHERE customer_id IS NOT NULL
           AND reversed_at IS NULL
           AND total_cents - advance_cents - cod_cents > 0
         ORDER BY created_at ASC, id ASC`,
      )
      .all<{ customer_id: number; due_cents: number; created_at: string }>(),
    db.prepare('SELECT customer_id, amount_cents FROM payments ORDER BY created_at ASC, id ASC').all<{
      customer_id: number;
      amount_cents: number;
    }>(),
  ]);
  return computeReceivables(sales.results ?? [], payments.results ?? []);
}

function receivableOf(map: Map<number, Receivable>, customerId: number | null): Receivable {
  if (customerId == null) {
    return { balanceCents: 0, overdueCents: 0, age0Cents: 0, age30Cents: 0, age60Cents: 0, oldestDays: null };
  }
  return (
    map.get(customerId) ?? { balanceCents: 0, overdueCents: 0, age0Cents: 0, age30Cents: 0, age60Cents: 0, oldestDays: null }
  );
}

/* -------------------------------------------------------------- sessions */

async function currentUser(req: Request, env: Env): Promise<UserRow | null> {
  const token = parseCookies(req.headers.get('cookie'))[SESSION_COOKIE];
  if (!token) return null;
  const key = await sessionKey(env.DB);
  const userId = await readSession(token, key);
  if (userId == null) return null;
  const user = await env.DB.prepare('SELECT * FROM users WHERE id = ?').bind(userId).first<UserRow>();
  return user ?? null;
}

async function sessionPayload(env: Env, user: UserRow | null) {
  const count = await env.DB.prepare('SELECT COUNT(*) AS n FROM users').first<{ n: number }>();
  const shopName = (await getSetting(env.DB, 'shop_name')) ?? 'My Shop';
  return {
    needsSetup: (count?.n ?? 0) === 0,
    user: user ? { id: user.id, email: user.email, name: user.name } : null,
    shop: { name: shopName },
  };
}

const loginAttempts = new Map<string, { count: number; resetAt: number }>();

function throttle(key: string): boolean {
  const now = Date.now();
  const entry = loginAttempts.get(key);
  if (!entry || entry.resetAt < now) {
    loginAttempts.set(key, { count: 1, resetAt: now + 300_000 });
    return true;
  }
  entry.count += 1;
  return entry.count <= 10;
}

/* ------------------------------------------------------------------ API */

export async function handleApi(req: Request, env: Env, url: URL): Promise<Response> {
  try {
    await ensureSchema(env.DB);
  } catch (error) {
    console.error('schema failed', error);
    return fail('Database is not available right now.', 500);
  }

  const method = req.method.toUpperCase();
  const secure = url.protocol === 'https:';

  if (method !== 'GET' && method !== 'HEAD') {
    const contentType = req.headers.get('content-type') ?? '';
    if (!contentType.includes('application/json')) return fail('Expected a JSON body.', 415);
    const origin = req.headers.get('origin');
    if (origin) {
      let originHost = '';
      try {
        originHost = new URL(origin).host;
      } catch {
        return fail('Bad request origin.', 403);
      }
      if (originHost !== url.host) return fail('Cross-origin request blocked.', 403);
    }
  }

  const parts = url.pathname.replace(/^\/api\/?/, '').split('/').filter(Boolean);
  const [resource, idPart, action] = parts;

  /* --- public routes --- */
  if (resource === 'session' && !idPart && method === 'GET') {
    const user = await currentUser(req, env);
    return json(await sessionPayload(env, user));
  }

  if (resource === 'setup' && method === 'POST') {
    const count = await env.DB.prepare('SELECT COUNT(*) AS n FROM users').first<{ n: number }>();
    if ((count?.n ?? 0) > 0) return fail('This shop already has an account.', 400);
    const body = await readJson(req);
    const email = text(body.email, 160).toLowerCase();
    const password = typeof body.password === 'string' ? body.password : '';
    const shopName = text(body.shopName, 80) || 'My Shop';
    const name = text(body.name, 80);
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return fail('Enter a valid email address.');
    if (password.length < 8) return fail('Password must be at least 8 characters.');
    const { hash, salt } = await hashPassword(password);
    const created = await env.DB.prepare(
      'INSERT INTO users (email, name, password_hash, salt, created_at) VALUES (?, ?, ?, ?, ?) RETURNING *',
    )
      .bind(email, name, hash, salt, new Date().toISOString())
      .first<UserRow>();
    if (!created) return fail('Could not create the account.', 500);
    await setSetting(env.DB, 'shop_name', shopName);
    const token = await createSession(created.id, await sessionKey(env.DB));
    return json(await sessionPayload(env, created), 200, { 'set-cookie': sessionCookie(token, secure) });
  }

  if (resource === 'login' && method === 'POST') {
    const ip = req.headers.get('cf-connecting-ip') ?? 'local';
    if (!throttle(ip)) return fail('Too many attempts. Wait a few minutes and try again.', 429);
    const body = await readJson(req);
    const email = text(body.email, 160).toLowerCase();
    const password = typeof body.password === 'string' ? body.password : '';
    const user = await env.DB.prepare('SELECT * FROM users WHERE email = ?').bind(email).first<UserRow>();
    if (!user || !(await verifyPassword(password, user.salt, user.password_hash))) {
      return fail('Email or password is incorrect.', 401);
    }
    loginAttempts.delete(ip);
    const token = await createSession(user.id, await sessionKey(env.DB));
    return json(await sessionPayload(env, user), 200, { 'set-cookie': sessionCookie(token, secure) });
  }

  if (resource === 'logout' && method === 'POST') {
    return json({ ok: true }, 200, { 'set-cookie': clearSessionCookie(secure) });
  }

  /* --- everything below requires a signed-in owner --- */
  const user = await currentUser(req, env);
  if (!user) return fail('Your session has expired. Please sign in again.', 401);
  const db = env.DB;

  if (resource === 'password' && method === 'POST') {
    const body = await readJson(req);
    const current = typeof body.currentPassword === 'string' ? body.currentPassword : '';
    const next = typeof body.newPassword === 'string' ? body.newPassword : '';
    if (!(await verifyPassword(current, user.salt, user.password_hash))) return fail('Current password is wrong.');
    if (next.length < 8) return fail('New password must be at least 8 characters.');
    const { hash, salt } = await hashPassword(next);
    await db.prepare('UPDATE users SET password_hash = ?, salt = ? WHERE id = ?').bind(hash, salt, user.id).run();
    return json({ ok: true });
  }

  if (resource === 'shop' && method === 'PATCH') {
    const body = await readJson(req);
    const shopName = text(body.name, 80);
    if (!shopName) return fail('Shop name is required.');
    await setSetting(db, 'shop_name', shopName);
    return json({ ok: true, shop: { name: shopName } });
  }

  /* --- products --- */
  if (resource === 'products') {
    if (!idPart) {
      if (method === 'GET') {
        const query = text(url.searchParams.get('q'), 80);
        const includeInactive = url.searchParams.get('all') === '1';
        const like = `%${query}%`;
        const rows = await db
          .prepare(
            `SELECT * FROM products
             WHERE (? = '' OR name LIKE ? OR sku LIKE ? OR category LIKE ?)
               ${includeInactive ? '' : 'AND active = 1'}
             ORDER BY name COLLATE NOCASE ASC`,
          )
          .bind(query, like, like, like)
          .all<ProductRow>();
        return json({ products: (rows.results ?? []).map(mapProduct) });
      }
      if (method === 'POST') {
        const body = await readJson(req);
        const name = text(body.name, 120);
        if (!name) return fail('Product name is required.');
        const price = Math.max(0, integer(body.priceCents));
        const cost = Math.max(0, integer(body.costCents));
        const stock = integer(body.stock);
        const lowStock = Math.max(0, integer(body.lowStock, 5));
        const row = await db
          .prepare(
            `INSERT INTO products (name, sku, category, price_cents, cost_cents, stock, low_stock, active, created_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?) RETURNING *`,
          )
          .bind(
            name,
            text(body.sku, 40),
            text(body.category, 60),
            price,
            cost,
            stock,
            lowStock,
            new Date().toISOString(),
          )
          .first<ProductRow>();
        if (!row) return fail('Could not save the product.', 500);
        if (stock !== 0) {
          await db
            .prepare(
              `INSERT INTO stock_movements (product_id, qty_delta, reason, unit_cost_cents, note, created_at, user_id)
               VALUES (?, ?, 'opening', ?, 'Opening stock', ?, ?)`,
            )
            .bind(row.id, stock, cost, new Date().toISOString(), user.id)
            .run();
        }
        return json({ product: mapProduct(row) }, 201);
      }
    }

    if (idPart === 'profit' && method === 'GET') {
      const days = Math.min(365, Math.max(7, integer(url.searchParams.get('days'), 30)));
      const cutoff = new Date(Date.now() - days * DAY_MS).toISOString();
      const rows = await db
        .prepare(
          `SELECT si.name AS name, SUM(si.qty) AS qty,
                  SUM(si.line_total_cents) AS revenue,
                  SUM(si.line_total_cents - si.qty * si.unit_cost_cents) AS profit
           FROM sale_items si JOIN sales s ON s.id = si.sale_id
           WHERE s.created_at >= ? AND s.reversed_at IS NULL
           GROUP BY si.name
           ORDER BY profit DESC, revenue DESC
           LIMIT 20`,
        )
        .bind(cutoff)
        .all<{ name: string; qty: number; revenue: number; profit: number }>();
      return json({
        days,
        products: (rows.results ?? []).map((row) => ({
          name: row.name,
          qty: row.qty,
          revenueCents: row.revenue,
          profitCents: row.profit,
        })),
      });
    }

    if (idPart === 'slow' && method === 'GET') {
      const days = Math.min(365, Math.max(7, integer(url.searchParams.get('days'), 60)));
      const cutoff = new Date(Date.now() - days * DAY_MS).toISOString();
      const rows = await db
        .prepare(
          `SELECT p.*, MAX(s.created_at) AS last_sold
           FROM products p
           LEFT JOIN sale_items si ON si.product_id = p.id
           LEFT JOIN sales s ON s.id = si.sale_id AND s.reversed_at IS NULL
           WHERE p.active = 1 AND p.stock > 0
           GROUP BY p.id
           HAVING last_sold IS NULL OR last_sold < ?
           ORDER BY p.stock * p.cost_cents DESC, p.name COLLATE NOCASE ASC
           LIMIT 20`,
        )
        .bind(cutoff)
        .all<ProductRow & { last_sold: string | null }>();
      return json({
        days,
        products: (rows.results ?? []).map((row) => ({
          ...mapProduct(row),
          lastSoldAt: row.last_sold ?? null,
          valueCents: row.stock * row.cost_cents,
        })),
      });
    }

    if (idPart === 'stocktake' && method === 'POST') {
      const body = await readJson(req);
      const rawItems = Array.isArray(body.items) ? body.items : [];
      if (rawItems.length === 0) return fail('Enter at least one counted quantity.');
      const ids = [...new Set(rawItems.map((item: { productId?: unknown }) => integer(item.productId)))].filter(
        (id) => id > 0,
      );
      if (ids.length === 0) return fail('No products to update.');
      const placeholders = ids.map(() => '?').join(',');
      const rows = await db
        .prepare(`SELECT * FROM products WHERE id IN (${placeholders})`)
        .bind(...ids)
        .all<ProductRow>();
      const byId = new Map((rows.results ?? []).map((row) => [row.id, row]));
      const now = new Date().toISOString();
      const statements: D1PreparedStatement[] = [];
      let updated = 0;
      for (const raw of rawItems as { productId?: unknown; counted?: unknown }[]) {
        const product = byId.get(integer(raw.productId));
        if (!product) return fail('One of the products no longer exists.');
        const counted = integer(raw.counted, -1);
        if (counted < 0) return fail(`Enter a counted quantity for ${product.name}.`);
        const delta = counted - product.stock;
        if (delta === 0) continue;
        updated += 1;
        statements.push(
          db.prepare('UPDATE products SET stock = ? WHERE id = ?').bind(counted, product.id),
          db
            .prepare(
              `INSERT INTO stock_movements (product_id, qty_delta, reason, note, created_at, user_id)
               VALUES (?, ?, 'stocktake', ?, ?, ?)`,
            )
            .bind(product.id, delta, `Counted ${counted} (was ${product.stock})`, now, user.id),
        );
      }
      if (statements.length === 0) return json({ updated: 0 });
      await db.batch(statements);
      return json({ updated });
    }

    if (idPart && !action) {
      const productId = integer(idPart);
      if (method === 'PATCH') {
        const body = await readJson(req);
        const current = await db.prepare('SELECT * FROM products WHERE id = ?').bind(productId).first<ProductRow>();
        if (!current) return fail('Product not found.', 404);
        const name = body.name === undefined ? current.name : text(body.name, 120);
        if (!name) return fail('Product name is required.');
        await db
          .prepare(
            `UPDATE products SET name = ?, sku = ?, category = ?, price_cents = ?, cost_cents = ?, low_stock = ?, active = ? WHERE id = ?`,
          )
          .bind(
            name,
            body.sku === undefined ? current.sku ?? '' : text(body.sku, 40),
            body.category === undefined ? current.category : text(body.category, 60),
            body.priceCents === undefined ? current.price_cents : Math.max(0, integer(body.priceCents)),
            body.costCents === undefined ? current.cost_cents : Math.max(0, integer(body.costCents)),
            body.lowStock === undefined ? current.low_stock : Math.max(0, integer(body.lowStock)),
            body.active === undefined ? current.active : body.active ? 1 : 0,
            productId,
          )
          .run();
        const updated = await db.prepare('SELECT * FROM products WHERE id = ?').bind(productId).first<ProductRow>();
        return json({ product: updated ? mapProduct(updated) : null });
      }
    }

    if (idPart && action === 'stock' && method === 'POST') {
      const productId = integer(idPart);
      const body = await readJson(req);
      const product = await db.prepare('SELECT * FROM products WHERE id = ?').bind(productId).first<ProductRow>();
      if (!product) return fail('Product not found.', 404);
      const delta = integer(body.qtyDelta);
      if (delta === 0) return fail('Enter how many units to add or remove.');
      if (product.stock + delta < 0) {
        return fail(`Only ${product.stock} in stock — stock cannot go below zero.`);
      }
      const unitCost = body.unitCostCents === undefined ? null : Math.max(0, integer(body.unitCostCents));
      const now = new Date().toISOString();
      await db.batch([
        db
          .prepare('UPDATE products SET stock = stock + ?, cost_cents = COALESCE(?, cost_cents) WHERE id = ?')
          .bind(delta, unitCost, productId),
        db
          .prepare(
            `INSERT INTO stock_movements (product_id, qty_delta, reason, unit_cost_cents, supplier, note, created_at, user_id)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
          )
          .bind(
            productId,
            delta,
            delta > 0 ? 'stock_in' : 'adjust',
            unitCost,
            text(body.supplier, 80),
            text(body.note, 160),
            now,
            user.id,
          ),
      ]);
      const updated = await db.prepare('SELECT * FROM products WHERE id = ?').bind(productId).first<ProductRow>();
      return json({ product: updated ? mapProduct(updated) : null });
    }

    if (idPart && action === 'movements' && method === 'GET') {
      const rows = await db
        .prepare(
          `SELECT id, qty_delta, reason, unit_cost_cents, supplier, note, created_at
           FROM stock_movements WHERE product_id = ? ORDER BY created_at DESC, id DESC LIMIT 12`,
        )
        .bind(integer(idPart))
        .all();
      return json({ movements: rows.results ?? [] });
    }
  }

  /* --- customers --- */
  if (resource === 'customers') {
    if (!idPart) {
      if (method === 'GET') {
        const query = text(url.searchParams.get('q'), 80);
        const like = `%${query}%`;
        const rows = await db
          .prepare(
                         `SELECT c.*,
               COALESCE((SELECT SUM(MAX(0, s.total_cents - s.advance_cents - s.cod_cents))
                         FROM sales s WHERE s.customer_id = c.id AND s.reversed_at IS NULL), 0) AS credit_total,
               COALESCE((SELECT SUM(s.advance_cents) FROM sales s WHERE s.customer_id = c.id), 0)
                 + COALESCE((SELECT SUM(amount_cents) FROM payments p WHERE p.customer_id = c.id), 0) AS paid_total
             FROM customers c
             WHERE (? = '' OR c.name LIKE ? OR c.phone LIKE ?)
             ORDER BY c.name COLLATE NOCASE ASC`,
          )
          .bind(query, like, like)
          .all<CustomerRow & { credit_total: number; paid_total: number }>();
        const receivables = await loadReceivables(db);
        const customers = (rows.results ?? []).map((row) => {
          const info = receivableOf(receivables, row.id);
          return {
            ...mapCustomer(row),
            creditTotalCents: row.credit_total,
            paidCents: row.paid_total,
            balanceCents: info.balanceCents,
            overdueCents: info.overdueCents,
            oldestDays: info.oldestDays,
          };
        });
        return json({ customers });
      }
      if (method === 'POST') {
        const body = await readJson(req);
        const name = text(body.name, 120);
        if (!name) return fail('Customer name is required.');
        const row = await db
          .prepare('INSERT INTO customers (name, phone, address, note, created_at) VALUES (?, ?, ?, ?, ?) RETURNING *')
          .bind(name, text(body.phone, 40), text(body.address, 240), text(body.note, 240), new Date().toISOString())
          .first<CustomerRow>();
        if (!row) return fail('Could not save the customer.', 500);
        return json({ customer: mapCustomer(row) }, 201);
      }
    }

    if (idPart && !action) {
      const customerId = integer(idPart);
      if (method === 'PATCH') {
        const body = await readJson(req);
        const current = await db.prepare('SELECT * FROM customers WHERE id = ?').bind(customerId).first<CustomerRow>();
        if (!current) return fail('Customer not found.', 404);
        const name = body.name === undefined ? current.name : text(body.name, 120);
        if (!name) return fail('Customer name is required.');
        await db
          .prepare('UPDATE customers SET name = ?, phone = ?, address = ?, note = ? WHERE id = ?')
          .bind(
            name,
            body.phone === undefined ? current.phone : text(body.phone, 40),
            body.address === undefined ? current.address : text(body.address, 240),
            body.note === undefined ? current.note : text(body.note, 240),
            customerId,
          )
          .run();
        const updated = await db.prepare('SELECT * FROM customers WHERE id = ?').bind(customerId).first<CustomerRow>();
        return json({ customer: updated ? mapCustomer(updated) : null });
      }

      if (method === 'GET') {
        const customer = await db.prepare('SELECT * FROM customers WHERE id = ?').bind(customerId).first<CustomerRow>();
        if (!customer) return fail('Customer not found.', 404);
        const [salesResult, paymentsResult, receivables] = await Promise.all([
          db
            .prepare(
              `SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_customer_name
               FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
               WHERE s.customer_id = ? ORDER BY s.created_at DESC, s.id DESC LIMIT 200`,
            )
            .bind(customerId)
            .all<SaleRow>(),
          db
            .prepare('SELECT * FROM payments WHERE customer_id = ? ORDER BY created_at DESC, id DESC LIMIT 200')
            .bind(customerId)
            .all<PaymentRow>(),
          loadReceivables(db),
        ]);
        const saleRows = salesResult.results ?? [];
        const paymentRows = paymentsResult.results ?? [];
        const itemsBySale = await loadSaleItems(db, saleRows.map((sale) => sale.id));
        const activeSales = saleRows.filter((sale) => !sale.reversed_at);

        // Payments are applied to the oldest credit sale first, for display.
        let pool = paymentRows.reduce((sum, payment) => sum + payment.amount_cents, 0);
        const outstanding = new Map<string, number>();
        const openSales = activeSales
          .filter((sale) => saleDueCents(sale) > 0)
          .sort((a, b) => a.created_at.localeCompare(b.created_at));
        for (const sale of openSales) {
          const due = saleDueCents(sale);
          const applied = Math.min(pool, due);
          pool -= applied;
          outstanding.set(sale.id, due - applied);
        }

        const info = receivableOf(receivables, customerId);

        return json({
          customer: mapCustomer(customer),
          creditTotalCents: activeSales.reduce((sum, sale) => sum + saleDueCents(sale), 0),
          paidCents:
            paymentRows.reduce((sum, payment) => sum + payment.amount_cents, 0) +
            saleRows.reduce((sum, sale) => sum + sale.advance_cents, 0),
          // The full ledger, not just the 200 rows shown, so this matches the
          // balance on the customer list.
          balanceCents: info.balanceCents,
          overdueCents: info.overdueCents,
          sales: saleRows.map((sale) => ({
            ...mapSale(sale),
            outstandingCents: outstanding.get(sale.id) ?? 0,
            items: itemsBySale.get(sale.id) ?? [],
          })),
          payments: paymentRows.map((payment) => ({
            id: payment.id,
            amountCents: payment.amount_cents,
            method: payment.method,
            note: payment.note,
            createdAt: payment.created_at,
          })),
        });
      }
    }

    if (idPart && action === 'payments' && method === 'POST') {
      const customerId = integer(idPart);
      const body = await readJson(req);
      const customer = await db.prepare('SELECT id FROM customers WHERE id = ?').bind(customerId).first();
      if (!customer) return fail('Customer not found.', 404);
      const amount = integer(body.amountCents);
      if (amount <= 0) return fail('Enter an amount greater than zero.');
      await db
        .prepare('INSERT INTO payments (id, customer_id, amount_cents, method, note, created_at) VALUES (?, ?, ?, ?, ?, ?)')
        .bind(
          crypto.randomUUID(),
          customerId,
          amount,
          text(body.method, 20) || 'cash',
          text(body.note, 160),
          new Date().toISOString(),
        )
        .run();
      return json({ ok: true }, 201);
    }
  }

  /* --- sales --- */
  if (resource === 'sales') {
    if (!idPart && method === 'GET') {
      const limit = Math.min(200, Math.max(1, integer(url.searchParams.get('limit'), 50)));
      const query = text(url.searchParams.get('q'), 60);
      const delivery = text(url.searchParams.get('delivery'), 40);
      const rangeKey = text(url.searchParams.get('days'), 10);
      const days = rangeKey === 'today' ? 1 : rangeKey === '7d' ? 7 : rangeKey === '30d' ? 30 : 0;

      const conditions: string[] = [];
      const values: unknown[] = [];
      if (query) {
        const like = `%${query}%`;
        const digits = query.replace(/\D/g, '');
        conditions.push(
          `(s.customer_name LIKE ? OR s.customer_phone LIKE ? OR c.name LIKE ?${
            digits ? ' OR s.order_no = ?' : ''
          } OR s.id IN (SELECT si.sale_id FROM sale_items si WHERE si.name LIKE ?))`,
        );
        values.push(like, like, like);
        if (digits) values.push(Number(digits));
        values.push(like);
      }
      if (delivery) {
        conditions.push('s.delivery_method = ?');
        values.push(delivery);
      }
      if (days > 0) {
        conditions.push('s.created_at >= ?');
        values.push(new Date(startOfShopDay(new Date()).getTime() - (days - 1) * DAY_MS).toISOString());
      }
      const where = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
      // Reversed orders stay in the list (marked) but never count in the totals;
      // the count of them explains why the list can be longer than the stat.
      const totalRow = await db
        .prepare(
          `SELECT COUNT(*) AS n,
                  COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN 1 ELSE 0 END), 0) AS active,
                  COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN s.total_cents ELSE 0 END), 0) AS total,
                  COALESCE(SUM(CASE WHEN s.reversed_at IS NULL THEN s.cod_cents ELSE 0 END), 0) AS cod,
                  COALESCE(SUM(CASE WHEN s.reversed_at IS NULL
                                    THEN MAX(0, s.total_cents - s.advance_cents - s.cod_cents) ELSE 0 END), 0) AS due
           FROM sales s LEFT JOIN customers c ON c.id = s.customer_id ${where}`,
        )
        .bind(...values)
        .first<{ n: number; active: number; total: number; cod: number; due: number }>();

      const rows = await db
        .prepare(
          `SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_customer_name
           FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
           ${where}
           ORDER BY s.created_at DESC, s.id DESC LIMIT ?`,
        )
        .bind(...values, limit)
        .all<SaleRow>();
      const sales = (rows.results ?? []).map(mapSale);
      const summary = {
        count: totalRow?.active ?? 0,
        reversedCount: (totalRow?.n ?? 0) - (totalRow?.active ?? 0),
        totalCents: totalRow?.total ?? 0,
        codCents: totalRow?.cod ?? 0,
        dueCents: totalRow?.due ?? 0,
      };
      const items = await loadSaleItems(db, sales.map((sale) => sale.id));
      return json({ sales: sales.map((sale) => ({ ...sale, items: items.get(sale.id) ?? [] })), summary });
    }

    if (!idPart && method === 'POST') {
      const body = await readJson(req);
      const rawItems = Array.isArray(body.items) ? body.items : [];
      if (rawItems.length === 0) return fail('Add at least one product to the sale.');

      const ids = [...new Set(rawItems.map((item: { productId?: unknown }) => integer(item.productId)))].filter(
        (id) => id > 0,
      );
      if (ids.length === 0) return fail('Add at least one product to the sale.');
      const placeholders = ids.map(() => '?').join(',');
      const productRows = await db
        .prepare(`SELECT * FROM products WHERE id IN (${placeholders})`)
        .bind(...ids)
        .all<ProductRow>();
      const productMap = new Map((productRows.results ?? []).map((row) => [row.id, row]));

      const lines: { product: ProductRow; qty: number }[] = [];
      for (const raw of rawItems as { productId?: unknown; qty?: unknown }[]) {
        const product = productMap.get(integer(raw.productId));
        const qty = integer(raw.qty);
        if (!product || !product.active) return fail('One of the products is no longer available.');
        if (qty <= 0) return fail(`Enter a quantity for ${product.name}.`);
        const already = lines.find((line) => line.product.id === product.id)?.qty ?? 0;
        if (already + qty > product.stock) {
          return fail(`${product.name}: only ${product.stock} in stock.`);
        }
        const existing = lines.find((line) => line.product.id === product.id);
        if (existing) existing.qty += qty;
        else lines.push({ product, qty });
      }

      const subtotal = lines.reduce((sum, line) => sum + line.product.price_cents * line.qty, 0);
      const discount = Math.min(Math.max(0, integer(body.discountCents)), subtotal);
      const total = subtotal - discount;
      const cost = lines.reduce((sum, line) => sum + line.product.cost_cents * line.qty, 0);

      const orderNo = await nextOrderNo(db);
      const advanceCents = Math.min(total, Math.max(0, integer(body.advanceCents)));
      const codCents = Math.min(
        Math.max(0, total - advanceCents),
        body.codCents === undefined || body.codCents === null || body.codCents === ''
          ? total - advanceCents
          : Math.max(0, integer(body.codCents)),
      );
      const dueCents = total - advanceCents - codCents;
      const deliveryMethod = text(body.deliveryMethod, 40);

      let customerId: number | null = body.customerId ? integer(body.customerId) : null;
      const customer = body.customer && typeof body.customer === 'object' ? body.customer : {};
      let snapshot = { name: '', phone: '', address: '' };
      if (customerId) {
        const existing = await db.prepare('SELECT * FROM customers WHERE id = ?').bind(customerId).first<CustomerRow>();
        if (existing) {
          snapshot = { name: existing.name, phone: existing.phone, address: existing.address };
        } else {
          customerId = null;
        }
      }
      if (!customerId && text(customer.name, 120)) {
        const created = await db
          .prepare('INSERT INTO customers (name, phone, address, note, created_at) VALUES (?, ?, ?, ?, ?) RETURNING *')
          .bind(
            text(customer.name, 120),
            text(customer.phone, 40),
            text(customer.address, 240),
            '',
            new Date().toISOString(),
          )
          .first<CustomerRow>();
        if (created) {
          customerId = created.id;
          snapshot = { name: created.name, phone: created.phone, address: created.address };
        }
      }
      if (!snapshot.name) {
        snapshot = {
          name: `CUS-${String(orderNo).padStart(2, '0')}`,
          phone: text(customer.phone, 40),
          address: text(customer.address, 240),
        };
      }

      // An unpaid balance needs a customer record so it stays on the ledger.
      if (!customerId && dueCents > 0) {
        const created = await db
          .prepare('INSERT INTO customers (name, phone, address, note, created_at) VALUES (?, ?, ?, ?, ?) RETURNING *')
          .bind(snapshot.name, snapshot.phone, snapshot.address, '', new Date().toISOString())
          .first<CustomerRow>();
        if (created) customerId = created.id;
      }

      const saleId = crypto.randomUUID();
      const now = new Date().toISOString();
      const paymentMethod: PaymentMethod = dueCents > 0 ? 'credit' : advanceCents >= total ? 'cash' : 'cod';
      const statements: D1PreparedStatement[] = [
        db
          .prepare(
            `INSERT INTO sales (id, created_at, order_no, customer_id, customer_name, customer_phone, customer_address,
                                delivery_method, payment_method, subtotal_cents, discount_cents, total_cents,
                                advance_cents, cod_cents, cost_cents, note, user_id)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
          )
          .bind(
            saleId,
            now,
            orderNo,
            customerId,
            snapshot.name,
            snapshot.phone,
            snapshot.address,
            deliveryMethod,
            paymentMethod,
            subtotal,
            discount,
            total,
            advanceCents,
            codCents,
            cost,
            text(body.note, 240),
            user.id,
          ),
      ];
      for (const line of lines) {
        const lineTotal = line.product.price_cents * line.qty;
        statements.push(
          db
            .prepare(
              `INSERT INTO sale_items (sale_id, product_id, name, qty, unit_price_cents, unit_cost_cents, line_total_cents)
               VALUES (?, ?, ?, ?, ?, ?, ?)`,
            )
            .bind(saleId, line.product.id, line.product.name, line.qty, line.product.price_cents, line.product.cost_cents, lineTotal),
          db.prepare('UPDATE products SET stock = stock - ? WHERE id = ?').bind(line.qty, line.product.id),
          db
            .prepare(
              `INSERT INTO stock_movements (product_id, qty_delta, reason, note, created_at, user_id)
               VALUES (?, ?, 'sale', ?, ?, ?)`,
            )
            .bind(line.product.id, -line.qty, `Sale ${orderLabel(orderNo)}`, now, user.id),
        );
      }
      await db.batch(statements);

      return json(
        {
          sale: {
            id: saleId,
            orderNo,
            orderLabel: orderLabel(orderNo),
            createdAt: now,
            customerId,
            customerName: snapshot.name,
            customerPhone: snapshot.phone,
            customerAddress: snapshot.address,
            deliveryMethod,
            paymentMethod,
            subtotalCents: subtotal,
            discountCents: discount,
            totalCents: total,
            advanceCents,
            codCents,
            dueCents,
            costCents: cost,
            note: text(body.note, 240),
          },
        },
        201,
      );
    }

    if (idPart && action === 'reverse' && method === 'POST') {
      const body = await readJson(req);
      const kind = text(body.kind, 20) === 'returned' ? 'returned' : 'void';
      const sale = await db.prepare('SELECT * FROM sales WHERE id = ?').bind(idPart).first<SaleRow>();
      if (!sale) return fail('Sale not found.', 404);
      if (sale.reversed_at) {
        return fail(`${orderLabel(sale.order_no)} was already ${sale.reversal_kind || 'reversed'}.`);
      }
      if (sale.payout_id) {
        return fail(`${orderLabel(sale.order_no)} is already settled in a courier payout, so it cannot be reversed.`);
      }
      const itemRows = await db
        .prepare('SELECT * FROM sale_items WHERE sale_id = ?')
        .bind(sale.id)
        .all<SaleItemRow>();
      const now = new Date().toISOString();
      const label = orderLabel(sale.order_no);
      const statements: D1PreparedStatement[] = [
        db
          .prepare('UPDATE sales SET reversed_at = ?, reversal_kind = ?, reversal_note = ? WHERE id = ?')
          .bind(now, kind, text(body.note, 160), sale.id),
      ];
      for (const item of itemRows.results ?? []) {
        if (item.product_id == null) continue;
        statements.push(
          db.prepare('UPDATE products SET stock = stock + ? WHERE id = ?').bind(item.qty, item.product_id),
          db
            .prepare(
              `INSERT INTO stock_movements (product_id, qty_delta, reason, note, created_at, user_id)
               VALUES (?, ?, ?, ?, ?, ?)`,
            )
            .bind(
              item.product_id,
              item.qty,
              kind === 'returned' ? 'return' : 'void',
              `${kind === 'returned' ? 'Returned' : 'Voided'} ${label}`,
              now,
              user.id,
            ),
        );
      }
      await db.batch(statements);
      return json({ ok: true });
    }

    if (idPart && method === 'GET') {
      const row = await db
        .prepare(
          `SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_customer_name
           FROM sales s LEFT JOIN customers c ON c.id = s.customer_id WHERE s.id = ?`,
        )
        .bind(idPart)
        .first<SaleRow>();
      if (!row) return fail('Sale not found.', 404);
      const items = await db.prepare('SELECT * FROM sale_items WHERE sale_id = ? ORDER BY id').bind(idPart).all();
      return json({ sale: { ...mapSale(row), items: items.results ?? [] } });
    }
  }

  /* --- suppliers --- */
  if (resource === 'suppliers') {
    if (!idPart) {
      if (method === 'GET') {
        const rows = await db
          .prepare(
            `SELECT s.*,
               COALESCE((SELECT SUM(total_cents) FROM purchases p WHERE p.supplier_id = s.id), 0) AS purchased_total,
               COALESCE((SELECT SUM(paid_cents) FROM purchases p WHERE p.supplier_id = s.id), 0)
                 + COALESCE((SELECT SUM(amount_cents) FROM supplier_payments sp WHERE sp.supplier_id = s.id), 0) AS paid_total,
               COALESCE((SELECT COUNT(*) FROM purchases p WHERE p.supplier_id = s.id), 0) AS purchase_count
             FROM suppliers s ORDER BY s.name COLLATE NOCASE ASC`,
          )
          .all<SupplierRow & { purchased_total: number; paid_total: number; purchase_count: number }>();
        return json({
          suppliers: (rows.results ?? []).map((row) => ({
            ...mapSupplier(row),
            purchasedCents: row.purchased_total,
            paidCents: row.paid_total,
            owedCents: Math.max(0, row.purchased_total - row.paid_total),
            purchaseCount: row.purchase_count,
          })),
        });
      }
      if (method === 'POST') {
        const body = await readJson(req);
        const name = text(body.name, 120);
        if (!name) return fail('Supplier name is required.');
        const row = await db
          .prepare(
            'INSERT INTO suppliers (name, phone, address, note, created_at) VALUES (?, ?, ?, ?, ?) RETURNING *',
          )
          .bind(name, text(body.phone, 40), text(body.address, 240), text(body.note, 240), new Date().toISOString())
          .first<SupplierRow>();
        if (!row) return fail('Could not save the supplier.', 500);
        return json({ supplier: mapSupplier(row) }, 201);
      }
    }

    if (idPart && action === 'payments' && method === 'POST') {
      const supplierId = integer(idPart);
      const body = await readJson(req);
      const supplier = await db
        .prepare(
          `SELECT s.id,
                  COALESCE((SELECT SUM(total_cents) FROM purchases p WHERE p.supplier_id = s.id), 0)
                    - COALESCE((SELECT SUM(paid_cents) FROM purchases p WHERE p.supplier_id = s.id), 0)
                    - COALESCE((SELECT SUM(amount_cents) FROM supplier_payments sp WHERE sp.supplier_id = s.id), 0) AS owed
           FROM suppliers s WHERE s.id = ?`,
        )
        .bind(supplierId)
        .first<{ id: number; owed: number }>();
      if (!supplier) return fail('Supplier not found.', 404);
      const amount = integer(body.amountCents);
      if (amount <= 0) return fail('Enter an amount greater than zero.');
      if (amount > supplier.owed) {
        return fail(`You only owe ৳${(supplier.owed / 100).toFixed(2)} to this supplier.`);
      }
      await db
        .prepare(
          'INSERT INTO supplier_payments (id, supplier_id, amount_cents, method, note, created_at, user_id) VALUES (?, ?, ?, ?, ?, ?, ?)',
        )
        .bind(
          crypto.randomUUID(),
          supplierId,
          amount,
          text(body.method, 20) || 'cash',
          text(body.note, 160),
          new Date().toISOString(),
          user.id,
        )
        .run();
      return json({ ok: true }, 201);
    }
  }

  /* --- purchases --- */
  if (resource === 'purchases') {
    if (!idPart && method === 'GET') {
      const limit = Math.min(200, Math.max(1, integer(url.searchParams.get('limit'), 100)));
      const [rows, totals, paymentRows, dueRows] = await Promise.all([
        db
          .prepare('SELECT * FROM purchases ORDER BY created_at DESC, id DESC LIMIT ?')
          .bind(limit)
          .all<PurchaseRow>(),
        db
          .prepare('SELECT COUNT(*) AS n, COALESCE(SUM(total_cents), 0) AS total FROM purchases')
          .first<{ n: number; total: number }>(),
        db
          .prepare('SELECT supplier_id, SUM(amount_cents) AS total FROM supplier_payments GROUP BY supplier_id')
          .all<{ supplier_id: number; total: number }>(),
        db
          .prepare(
            'SELECT id, supplier_id, total_cents, paid_cents FROM purchases ORDER BY created_at ASC, id ASC',
          )
          .all<{ id: string; supplier_id: number | null; total_cents: number; paid_cents: number }>(),
      ]);
      const paymentsBySupplier = new Map((paymentRows.results ?? []).map((row) => [row.supplier_id, row.total]));
      const outstanding = allocateSupplierPayments(dueRows.results ?? [], paymentsBySupplier);
      // The stat and the rows read the same allocation, so they cannot disagree.
      const owedCents = [...outstanding.values()].reduce((sum, due) => sum + due, 0);
      const purchases = rows.results ?? [];
      const grouped = new Map<string, PurchaseItemRow[]>();
      if (purchases.length > 0) {
        const placeholders = purchases.map(() => '?').join(',');
        const items = await db
          .prepare(`SELECT * FROM purchase_items WHERE purchase_id IN (${placeholders}) ORDER BY id ASC`)
          .bind(...purchases.map((purchase) => purchase.id))
          .all<PurchaseItemRow>();
        for (const item of items.results ?? []) {
          const list = grouped.get(item.purchase_id) ?? [];
          list.push(item);
          grouped.set(item.purchase_id, list);
        }
      }
      return json({
        purchases: purchases.map((purchase) => ({
          ...mapPurchase(purchase, outstanding.get(purchase.id) ?? 0),
          items: (grouped.get(purchase.id) ?? []).map(mapPurchaseItem),
        })),
        totals: { count: totals?.n ?? 0, totalCents: totals?.total ?? 0, dueCents: owedCents },
      });
    }

    if (!idPart && method === 'POST') {
      const body = await readJson(req);
      const rawItems = Array.isArray(body.items) ? body.items : [];
      if (rawItems.length === 0) return fail('Add at least one product to the purchase.');
      const ids = [...new Set(rawItems.map((item: { productId?: unknown }) => integer(item.productId)))].filter(
        (id) => id > 0,
      );
      if (ids.length === 0) return fail('Add at least one product to the purchase.');
      const placeholders = ids.map(() => '?').join(',');
      const productRows = await db
        .prepare(`SELECT * FROM products WHERE id IN (${placeholders})`)
        .bind(...ids)
        .all<ProductRow>();
      const productMap = new Map((productRows.results ?? []).map((row) => [row.id, row]));

      const lines: { product: ProductRow; qty: number; unitCost: number }[] = [];
      for (const raw of rawItems as { productId?: unknown; qty?: unknown; unitCostCents?: unknown }[]) {
        const product = productMap.get(integer(raw.productId));
        const qty = integer(raw.qty);
        if (!product) return fail('One of the products no longer exists.');
        if (qty <= 0) return fail(`Enter a quantity for ${product.name}.`);
        const existing = lines.find((line) => line.product.id === product.id);
        if (existing) existing.qty += qty;
        else
          lines.push({
            product,
            qty,
            unitCost: Math.max(0, integer(raw.unitCostCents, product.cost_cents)),
          });
      }

      const total = lines.reduce((sum, line) => sum + line.qty * line.unitCost, 0);
      const paid = Math.min(Math.max(0, integer(body.paidCents)), total);

      let supplierId: number | null = body.supplierId ? integer(body.supplierId) : null;
      let supplierName = '';
      if (supplierId) {
        const row = await db.prepare('SELECT name FROM suppliers WHERE id = ?').bind(supplierId).first<{ name: string }>();
        if (row) supplierName = row.name;
        else supplierId = null;
      }
      const newSupplierName = text(body.supplier?.name, 120);
      if (!supplierId && newSupplierName) {
        const created = await db
          .prepare(
            'INSERT INTO suppliers (name, phone, address, note, created_at) VALUES (?, ?, ?, ?, ?) RETURNING id',
          )
          .bind(
            newSupplierName,
            text(body.supplier?.phone, 40),
            text(body.supplier?.address, 240),
            '',
            new Date().toISOString(),
          )
          .first<{ id: number }>();
        supplierId = created?.id ?? null;
        supplierName = newSupplierName;
      }
      if (!supplierName) supplierName = text(body.supplierName, 120);

      const purchaseId = crypto.randomUUID();
      const now = new Date().toISOString();
      const statements: D1PreparedStatement[] = [
        db
          .prepare(
            'INSERT INTO purchases (id, created_at, supplier_id, supplier_name, total_cents, paid_cents, note, user_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)',
          )
          .bind(purchaseId, now, supplierId, supplierName, total, paid, text(body.note, 240), user.id),
      ];
      for (const line of lines) {
        statements.push(
          db
            .prepare(
              'INSERT INTO purchase_items (purchase_id, product_id, name, qty, unit_cost_cents, line_total_cents) VALUES (?, ?, ?, ?, ?, ?)',
            )
            .bind(purchaseId, line.product.id, line.product.name, line.qty, line.unitCost, line.qty * line.unitCost),
          db
            .prepare(
              'UPDATE products SET stock = stock + ?, cost_cents = CASE WHEN ? > 0 THEN ? ELSE cost_cents END WHERE id = ?',
            )
            .bind(line.qty, line.unitCost, line.unitCost, line.product.id),
          db
            .prepare(
              `INSERT INTO stock_movements (product_id, qty_delta, reason, unit_cost_cents, supplier, note, created_at, user_id)
               VALUES (?, ?, 'purchase', ?, ?, ?, ?, ?)`,
            )
            .bind(
              line.product.id,
              line.qty,
              line.unitCost,
              supplierName,
              `Purchase from ${supplierName || 'supplier'}`,
              now,
              user.id,
            ),
        );
      }
      await db.batch(statements);

      return json(
        {
          purchase: {
            id: purchaseId,
            createdAt: now,
            supplierId,
            supplierName,
            totalCents: total,
            paidCents: paid,
            dueCents: Math.max(0, total - paid),
            note: text(body.note, 240),
            items: lines.map((line) => ({
              productId: line.product.id,
              name: line.product.name,
              qty: line.qty,
              unitCostCents: line.unitCost,
              lineTotalCents: line.qty * line.unitCost,
            })),
          },
        },
        201,
      );
    }
  }

  /* --- expenses --- */
  if (resource === 'expenses') {
    if (!idPart && method === 'GET') {
      const limit = Math.min(300, Math.max(1, integer(url.searchParams.get('limit'), 150)));
      // Lifetime figures for the stat cards; the list itself is capped by limit.
      const [rows, totals] = await Promise.all([
        db
          .prepare('SELECT * FROM expenses ORDER BY created_at DESC, id DESC LIMIT ?')
          .bind(limit)
          .all<ExpenseRow>(),
        db
          .prepare('SELECT COUNT(*) AS n, COALESCE(SUM(amount_cents), 0) AS total FROM expenses')
          .first<{ n: number; total: number }>(),
      ]);
      return json({
        expenses: (rows.results ?? []).map(mapExpense),
        totals: { count: totals?.n ?? 0, totalCents: totals?.total ?? 0 },
      });
    }
    if (!idPart && method === 'POST') {
      const body = await readJson(req);
      const category = text(body.category, 40);
      if (!category) return fail('Choose an expense category.');
      const amount = integer(body.amountCents);
      if (amount <= 0) return fail('Enter an expense amount greater than zero.');
      const id = crypto.randomUUID();
      const now = new Date().toISOString();
      await db
        .prepare('INSERT INTO expenses (id, created_at, category, amount_cents, note, user_id) VALUES (?, ?, ?, ?, ?, ?)')
        .bind(id, now, category, amount, text(body.note, 240), user.id)
        .run();
      return json({ expense: { id, createdAt: now, category, amountCents: amount, note: text(body.note, 240) } }, 201);
    }
  }

  /* --- courier payouts --- */
  if (resource === 'courier') {
    if (!idPart && method === 'GET') {
      const awaitingRows = await db
        .prepare(
          `SELECT s.*, COALESCE(NULLIF(s.customer_name, ''), c.name, '') AS resolved_customer_name
           FROM sales s LEFT JOIN customers c ON c.id = s.customer_id
           WHERE s.cod_cents > 0 AND s.payout_id IS NULL AND s.reversed_at IS NULL
             AND s.delivery_method <> '' AND s.delivery_method <> 'Self Pickup'
           ORDER BY s.created_at ASC, s.id ASC LIMIT 300`,
        )
        .all<SaleRow>();
      const awaiting = (awaitingRows.results ?? []).map(mapSale);
      const buckets = new Map<string, { method: string; orders: number; codCents: number }>();
      for (const sale of awaiting) {
        const entry = buckets.get(sale.deliveryMethod) ?? {
          method: sale.deliveryMethod,
          orders: 0,
          codCents: 0,
        };
        entry.orders += 1;
        entry.codCents += sale.codCents;
        buckets.set(sale.deliveryMethod, entry);
      }

      const payoutRows = await db
        .prepare(
          `SELECT p.*, COALESCE(SUM(s.cod_cents), 0) AS settled, COUNT(s.id) AS order_count
           FROM courier_payouts p LEFT JOIN sales s ON s.payout_id = p.id
           GROUP BY p.id ORDER BY p.created_at DESC, p.id DESC LIMIT 50`,
        )
        .all<CourierPayoutRow & { settled: number; order_count: number }>();

      const returnChargesRow = await db
        .prepare("SELECT COALESCE(SUM(amount_cents), 0) AS total FROM expenses WHERE category = ?")
        .bind('Courier return charge')
        .first<{ total: number }>();
      const returnChargesCents = returnChargesRow?.total ?? 0;

      return json({
        awaiting,
        methods: [...buckets.values()].sort((a, b) => b.codCents - a.codCents),
        payouts: (payoutRows.results ?? []).map((row) => {
          const settled = row.settled ?? 0;
          const storedExpected = row.expected_cents ?? 0;
          const serviceFee = row.service_fee_cents ?? 0;
          const rateBps = row.service_fee_rate_bps ?? 0;
          const base = Math.max(0, settled);
          const derivedFee = serviceFee > 0 ? serviceFee : Math.floor(base * rateBps / 10000);
          const expected = storedExpected > 0 ? storedExpected : Math.max(0, base - derivedFee);
          return {
            ...mapCourierPayout(row),
            codCents: settled,
            expectedCents: expected,
            orderCount: row.order_count,
            varianceCents: (row.amount_cents ?? 0) - expected,
          };
        }),
        returnChargesCents,
      });
    }

    if (!idPart && method === 'POST') {
      const body = await readJson(req);
      const method = text(body.method, 40);
      if (!method) return fail('Choose a delivery method.');
      const rawIds = Array.isArray(body.orderIds) ? body.orderIds : [];
      const orderIds = [...new Set(rawIds.map((id: unknown) => text(id, 60)))].filter(Boolean);
      if (orderIds.length === 0) return fail('Select at least one order in this payout.');

      const placeholders = orderIds.map(() => '?').join(',');
      const rows = await db
        .prepare(`SELECT * FROM sales WHERE id IN (${placeholders})`)
        .bind(...orderIds)
        .all<SaleRow>();
      const sales = rows.results ?? [];
      if (sales.length !== orderIds.length) return fail('One of the orders could not be found.');

      if (method.toLowerCase() === 'self pickup') return fail('Self-pickup orders are collected by hand, not via courier payout.');
      let codTotal = 0;
      for (const sale of sales) {
        if (sale.payout_id) return fail(`${orderLabel(sale.order_no)} was already settled.`);
        if (sale.delivery_method !== method) {
          return fail(`${orderLabel(sale.order_no)} is not a ${method} order.`);
        }
        if ((sale.cod_cents ?? 0) <= 0) return fail(`${orderLabel(sale.order_no)} has no COD to settle.`);
        codTotal += sale.cod_cents ?? 0;
      }
      const deliveryTotal = 0;

      const amount = Math.max(0, integer(body.amountCents));
      const charge = Math.max(0, integer(body.chargeCents));
      if (amount <= 0) return fail('Enter the amount the courier sent you.');

      const discountCents = Math.max(0, integer(body.discountCents));
      const payoutRef = text(body.payoutRef ?? body.payout_ref, 60);
      const feeModeRaw = String(body.serviceFeeMode ?? body.service_fee_mode ?? 'FIXED').toUpperCase();
      const feeMode = feeModeRaw === 'PERCENT' ? 'PERCENT' : 'FIXED';
      const feePercent = Number(body.serviceFeePercent ?? body.service_fee_percent ?? 0);
      const rateBps = Math.round((Number.isFinite(feePercent) ? feePercent : 0) * 100);
      const rate = Math.min(10000, Math.max(0, rateBps));
      const fixedFee = Math.max(0, integer(body.serviceFeeCents ?? body.service_fee_cents));
      const base = Math.max(0, codTotal - deliveryTotal);
      const serviceFee = feeMode === 'PERCENT' ? Math.floor(base * rate / 10000) : fixedFee;
      const expected = Math.max(0, base - serviceFee);

      const id = crypto.randomUUID();
      const now = new Date().toISOString();
      const note = text(body.note, 240);
      await db.batch([
        db
          .prepare(
            'INSERT INTO courier_payouts (id, created_at, method, amount_cents, charge_cents, discount_cents, delivery_charge_cents, service_fee_cents, service_fee_mode, service_fee_rate_bps, expected_cents, payout_ref, note, user_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)',
          )
          .bind(id, now, method, amount, charge, discountCents, deliveryTotal, serviceFee, feeMode, rate, expected, payoutRef, note, user.id),
        ...sales.map((sale) => db.prepare('UPDATE sales SET payout_id = ? WHERE id = ?').bind(id, sale.id)),
      ]);

      return json(
        {
          payout: {
            id,
            createdAt: now,
            method,
            amountCents: amount,
            chargeCents: charge,
            discountCents,
            deliveryChargeCents: deliveryTotal,
            serviceFeeCents: serviceFee,
            serviceFeeMode: feeMode,
            serviceFeeRateBps: rate,
            expectedCents: expected,
            payoutRef,
            note,
            orderCount: sales.length,
            varianceCents: amount - expected,
          },
        },
        201,
      );
    }
  }

  /* --- backup and restore --- */
  if (resource === 'backup') {
    if (!idPart && method === 'GET') {
      const entries = await Promise.all(
        BACKUP_TABLES.map(async ({ table }) => {
          const rows = await db.prepare(`SELECT * FROM ${table}`).all<Record<string, unknown>>();
          return [table, rows.results ?? []] as const;
        }),
      );
      return json({
        version: 1,
        createdAt: new Date().toISOString(),
        shop: { name: (await getSetting(db, 'shop_name')) ?? 'My Shop' },
        orderSeq: await getSetting(db, 'order_seq'),
        data: Object.fromEntries(entries),
      });
    }

    if (idPart === 'restore' && method === 'POST') {
      const body = await readJson(req);
      const payload = body.data && typeof body.data === 'object' ? (body.data as Record<string, unknown>) : null;
      if (!payload) return fail('That file is not a ShopDesk backup.');
      const counts = await db
        .prepare(
          `SELECT (SELECT COUNT(*) FROM sales) AS sales,
                  (SELECT COUNT(*) FROM purchases) AS purchases,
                  (SELECT COUNT(*) FROM expenses) AS expenses,
                  (SELECT COUNT(*) FROM payments) AS payments`,
        )
        .first<{ sales: number; purchases: number; expenses: number; payments: number }>();
      const existing = (counts?.sales ?? 0) + (counts?.purchases ?? 0) + (counts?.expenses ?? 0) + (counts?.payments ?? 0);
      if (existing > 0) {
        return fail('Restore only works on a shop with no sales, purchases, expenses or payments yet.');
      }

      for (const { table } of BACKUP_TABLES) {
        await db.prepare(`DELETE FROM ${table}`).run();
      }

      let inserted = 0;
      for (const { table, columns } of BACKUP_TABLES) {
        const rows = Array.isArray(payload[table]) ? (payload[table] as Record<string, unknown>[]) : [];
        if (rows.length === 0) continue;
        // Only write columns the file actually has, so older backups still load.
        const present = columns.filter((column) => rows.some((row) => row[column] !== undefined));
        if (present.length === 0) continue;
        const statements = rows.map((row) =>
          db
            .prepare(`INSERT INTO ${table} (${present.join(', ')}) VALUES (${present.map(() => '?').join(', ')})`)
            .bind(...present.map((column) => row[column] ?? null)),
        );
        for (let index = 0; index < statements.length; index += 50) {
          await db.batch(statements.slice(index, index + 50));
          inserted += Math.min(50, statements.length - index);
        }
      }

      const shop = body.shop && typeof body.shop === 'object' ? text((body.shop as { name?: unknown }).name, 80) : '';
      if (shop) await setSetting(db, 'shop_name', shop);
      const orderSeq = typeof body.orderSeq === 'string' ? body.orderSeq : '';
      if (orderSeq) await setSetting(db, 'order_seq', orderSeq);
      return json({ ok: true, rows: inserted });
    }
  }

  /* --- dashboard --- */
  if (resource === 'dashboard' && method === 'GET') {
    const range = text(url.searchParams.get('range'), 10) || 'today';
    const days = range === '30d' ? 30 : range === '7d' ? 7 : 1;
    const todayStart = startOfShopDay(new Date());
    const start = new Date(todayStart.getTime() - (days - 1) * DAY_MS);
    const end = new Date(todayStart.getTime() + DAY_MS);
    const startIso = start.toISOString();
    const endIso = end.toISOString();

    const salesRows = await db
      .prepare('SELECT * FROM sales WHERE created_at >= ? AND created_at < ? AND reversed_at IS NULL ORDER BY created_at ASC')
      .bind(startIso, endIso)
      .all<SaleRow>();
    const sales = salesRows.results ?? [];

    const totals = {
      revenueCents: 0,
      costCents: 0,
      profitCents: 0,
      salesCount: sales.length,
      advanceCents: 0,
      codCents: 0,
      dueCents: 0,
      discountCents: 0,
      expensesCents: 0,
      courierChargeCents: 0,
      netProfitCents: 0,
    };
    const bucket = new Map<string, { revenueCents: number; count: number }>();
    for (let i = 0; i < days; i += 1) {
      bucket.set(shopDayKey(new Date(start.getTime() + i * DAY_MS)), { revenueCents: 0, count: 0 });
    }
    for (const sale of sales) {
      totals.revenueCents += sale.total_cents;
      totals.costCents += sale.cost_cents;
      totals.discountCents += sale.discount_cents;
      totals.advanceCents += sale.advance_cents ?? 0;
      totals.codCents += sale.cod_cents ?? 0;
      totals.dueCents += saleDueCents(sale);
      const key = shopDayKey(new Date(sale.created_at));
      const entry = bucket.get(key);
      if (entry) {
        entry.revenueCents += sale.total_cents;
        entry.count += 1;
      }
    }
    totals.profitCents = totals.revenueCents - totals.costCents;

    const [expenseRow, courierRow] = await Promise.all([
      db
        .prepare('SELECT COALESCE(SUM(amount_cents), 0) AS total FROM expenses WHERE created_at >= ? AND created_at < ?')
        .bind(startIso, endIso)
        .first<{ total: number }>(),
      db
        .prepare(
          'SELECT COALESCE(SUM(charge_cents), 0) AS total FROM courier_payouts WHERE created_at >= ? AND created_at < ?',
        )
        .bind(startIso, endIso)
        .first<{ total: number }>(),
    ]);
    totals.expensesCents = expenseRow?.total ?? 0;
    totals.courierChargeCents = courierRow?.total ?? 0;
    totals.netProfitCents = totals.profitCents - totals.expensesCents - totals.courierChargeCents;

    const topRows = await db
      .prepare(
        `SELECT si.name AS name, SUM(si.qty) AS qty, SUM(si.line_total_cents) AS revenue,
                SUM(si.line_total_cents - si.qty * si.unit_cost_cents) AS profit
         FROM sale_items si JOIN sales s ON s.id = si.sale_id
         WHERE s.created_at >= ? AND s.created_at < ? AND s.reversed_at IS NULL
         GROUP BY si.name ORDER BY revenue DESC LIMIT 6`,
      )
      .bind(startIso, endIso)
      .all<{ name: string; qty: number; revenue: number; profit: number }>();

    const lowStockRows = await db
      .prepare(
        `SELECT * FROM products WHERE active = 1 AND stock <= low_stock
         ORDER BY (stock - low_stock) ASC, name COLLATE NOCASE ASC LIMIT 8`,
      )
      .all<ProductRow>();

    const receivables = await loadReceivables(db);
    const customerRows = await db.prepare('SELECT * FROM customers').all<CustomerRow>();
    const debtors = (customerRows.results ?? [])
      .map((customer) => ({
        id: customer.id,
        name: customer.name,
        phone: customer.phone,
        ...receivableOf(receivables, customer.id),
      }))
      .filter((row) => row.balanceCents > 0)
      .sort((a, b) => b.balanceCents - a.balanceCents);

    return json({
      range,
      days,
      totals,
      series: [...bucket.entries()].map(([day, value]) => ({ day, ...value })),
      topProducts: (topRows.results ?? []).map((row) => ({
        name: row.name,
        qty: row.qty,
        revenueCents: row.revenue,
        profitCents: row.profit,
      })),
      lowStock: (lowStockRows.results ?? []).map(mapProduct),
      receivables: {
        owedCents: debtors.reduce((sum, row) => sum + row.balanceCents, 0),
        overdueCents: debtors.reduce((sum, row) => sum + row.overdueCents, 0),
        debtors: debtors.slice(0, 5),
        debtorCount: debtors.length,
      },
    });
  }

  return fail('Not found.', 404);
}

async function readJson(req: Request): Promise<Record<string, any>> {
  try {
    const data = await req.json();
    return data && typeof data === 'object' ? (data as Record<string, any>) : {};
  } catch {
    return {};
  }
}
