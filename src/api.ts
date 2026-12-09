export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
    this.name = 'ApiError';
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    credentials: 'same-origin',
    ...init,
    headers: { 'content-type': 'application/json', ...(init?.headers ?? {}) },
  });
  const raw = await response.text();
  let data: any = null;
  if (raw) {
    try {
      data = JSON.parse(raw);
    } catch {
      data = null;
    }
  }
  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/api/session') && !path.startsWith('/api/login')) {
      window.dispatchEvent(new Event('sd:unauthorized'));
    }
    throw new ApiError(data?.error ?? `Something went wrong (${response.status}).`, response.status);
  }
  return data as T;
}

const get = <T>(path: string) => request<T>(path);
const post = <T>(path: string, body: unknown = {}) => request<T>(path, { method: 'POST', body: JSON.stringify(body) });
const patch = <T>(path: string, body: unknown) => request<T>(path, { method: 'PATCH', body: JSON.stringify(body) });

/* ------------------------------------------------------------------ types */

export type PaymentMethod = 'cash' | 'transfer' | 'credit' | 'cod';
export type RangeKey = 'today' | '7d' | '30d';

export interface User {
  id: number;
  email: string;
  name: string;
}

export interface SessionInfo {
  needsSetup: boolean;
  user: User | null;
  shop: { name: string };
}

export interface Product {
  id: number;
  name: string;
  sku: string;
  category: string;
  priceCents: number;
  costCents: number;
  stock: number;
  lowStock: number;
  active: number;
  createdAt: string;
}

export interface Customer {
  id: number;
  name: string;
  phone: string;
  address: string;
  note: string;
  createdAt: string;
  creditTotalCents?: number;
  paidCents?: number;
  balanceCents?: number;
  overdueCents?: number;
  oldestDays?: number | null;
}

export interface SaleItem {
  productId: number | null;
  name: string;
  qty: number;
  unitPriceCents: number;
  lineTotalCents: number;
}

export interface Sale {
  id: string;
  orderNo: number | null;
  orderLabel: string;
  createdAt: string;
  customerId: number | null;
  customerName: string | null;
  customerPhone: string;
  customerAddress: string;
  deliveryMethod: string;
  paymentMethod: PaymentMethod;
  subtotalCents: number;
  discountCents: number;
  totalCents: number;
  advanceCents: number;
  codCents: number;
  dueCents: number;
  costCents: number;
  note: string;
  payoutId?: string | null;
  reversedAt?: string | null;
  reversalKind?: string;
  reversalNote?: string;
  items?: SaleItem[];
  outstandingCents?: number;
}

export interface Payment {
  id: string;
  amountCents: number;
  method: string;
  note: string;
  createdAt: string;
}

export interface Supplier {
  id: number;
  name: string;
  phone: string;
  address: string;
  note: string;
  createdAt: string;
  purchasedCents?: number;
  paidCents?: number;
  owedCents?: number;
  purchaseCount?: number;
}

export interface SlowMover extends Product {
  lastSoldAt: string | null;
  valueCents: number;
}

export interface BackupFile {
  version: number;
  createdAt: string;
  shop: { name: string };
  orderSeq: string | null;
  data: Record<string, Record<string, unknown>[]>;
}

export interface PurchaseItem {
  productId: number | null;
  name: string;
  qty: number;
  unitCostCents: number;
  lineTotalCents: number;
}

export interface Purchase {
  id: string;
  createdAt: string;
  supplierId: number | null;
  supplierName: string;
  totalCents: number;
  paidCents: number;
  dueCents: number;
  note: string;
  items?: PurchaseItem[];
}

export interface Expense {
  id: string;
  createdAt: string;
  category: string;
  amountCents: number;
  note: string;
}

export interface SalesSummary {
  count: number;
  reversedCount: number;
  totalCents: number;
  codCents: number;
  dueCents: number;
}

export type SalesRange = 'all' | 'today' | '7d' | '30d';

export interface SalesQuery {
  q?: string;
  delivery?: string;
  days?: SalesRange;
  limit?: number;
}

export interface CourierOrder extends Sale {}

export interface CourierMethodSummary {
  method: string;
  orders: number;
  codCents: number;
}

export interface CourierPayout {
  id: string;
  createdAt: string;
  method: string;
  amountCents: number;
  chargeCents: number;
  discountCents?: number;
  deliveryChargeCents?: number;
  serviceFeeCents?: number;
  serviceFeeMode?: string;
  serviceFeeRateBps?: number;
  expectedCents: number;
  payoutRef?: string;
  varianceCents: number;
  orderCount: number;
  note: string;
}

export interface CourierData {
  awaiting: CourierOrder[];
  methods: CourierMethodSummary[];
  payouts: CourierPayout[];
  returnChargesCents?: number;
}

export interface CustomerDetail {
  customer: Customer;
  creditTotalCents: number;
  paidCents: number;
  balanceCents: number;
  overdueCents: number;
  sales: Sale[];
  payments: Payment[];
}

export interface Movement {
  id: number;
  qty_delta: number;
  reason: string;
  unit_cost_cents: number | null;
  supplier: string;
  note: string;
  created_at: string;
}

export interface DashboardData {
  range: RangeKey;
  days: number;
  totals: {
    revenueCents: number;
    costCents: number;
    profitCents: number;
    salesCount: number;
    advanceCents: number;
    codCents: number;
    dueCents: number;
    discountCents: number;
    expensesCents: number;
    courierChargeCents: number;
    netProfitCents: number;
  };
  series: { day: string; revenueCents: number; count: number }[];
  topProducts: { name: string; qty: number; revenueCents: number; profitCents: number }[];
  lowStock: Product[];
  receivables: {
    owedCents: number;
    overdueCents: number;
    debtorCount: number;
    debtors: { id: number; name: string; phone: string; balanceCents: number; overdueCents: number; oldestDays: number | null }[];
  };
}

/* -------------------------------------------------------------------- api */

export const api = {
  session: () => get<SessionInfo>('/api/session'),
  setup: (body: { shopName: string; name: string; email: string; password: string }) => post<SessionInfo>('/api/setup', body),
  login: (email: string, password: string) => post<SessionInfo>('/api/login', { email, password }),
  logout: () => post<{ ok: boolean }>('/api/logout'),
  changePassword: (currentPassword: string, newPassword: string) =>
    post<{ ok: boolean }>('/api/password', { currentPassword, newPassword }),
  renameShop: (name: string) => patch<{ ok: boolean; shop: { name: string } }>('/api/shop', { name }),

  products: (includeInactive = false) =>
    get<{ products: Product[] }>(`/api/products${includeInactive ? '?all=1' : ''}`),
  createProduct: (body: Record<string, unknown>) => post<{ product: Product }>('/api/products', body),
  updateProduct: (id: number, body: Record<string, unknown>) => patch<{ product: Product }>(`/api/products/${id}`, body),
  addStock: (id: number, body: { qtyDelta: number; unitCostCents?: number; supplier?: string; note?: string }) =>
    post<{ product: Product }>(`/api/products/${id}/stock`, body),
  movements: (id: number) => get<{ movements: Movement[] }>(`/api/products/${id}/movements`),
  slowMovers: (days = 60) => get<{ days: number; products: SlowMover[] }>(`/api/products/slow?days=${days}`),
  productProfit: (days = 30) =>
    get<{ days: number; products: { name: string; qty: number; revenueCents: number; profitCents: number }[] }>(
      `/api/products/profit?days=${days}`,
    ),

  customers: (query = '') => get<{ customers: Customer[] }>(`/api/customers?q=${encodeURIComponent(query)}`),
  createCustomer: (body: Record<string, unknown>) => post<{ customer: Customer }>('/api/customers', body),
  updateCustomer: (id: number, body: Record<string, unknown>) => patch<{ customer: Customer }>(`/api/customers/${id}`, body),
  customer: (id: number) => get<CustomerDetail>(`/api/customers/${id}`),
  addPayment: (id: number, body: { amountCents: number; method?: string; note?: string }) =>
    post<{ ok: boolean }>(`/api/customers/${id}/payments`, body),

  sales: (query: SalesQuery = {}) => {
    const params = new URLSearchParams();
    params.set('limit', String(query.limit ?? 100));
    if (query.q) params.set('q', query.q);
    if (query.delivery) params.set('delivery', query.delivery);
    if (query.days && query.days !== 'all') params.set('days', query.days);
    return get<{ sales: Sale[]; summary: SalesSummary }>(`/api/sales?${params.toString()}`);
  },
  createSale: (body: Record<string, unknown>) => post<{ sale: Sale }>('/api/sales', body),
  reverseSale: (id: string, body: { kind: 'void' | 'returned'; note?: string }) =>
    post<{ ok: boolean }>(`/api/sales/${id}/reverse`, body),
  stocktake: (items: { productId: number; counted: number }[]) =>
    post<{ updated: number }>('/api/products/stocktake', { items }),

  courier: () => get<CourierData>('/api/courier'),
  createPayout: (body: {
    method: string;
    orderIds: string[];
    amountCents: number;
    chargeCents?: number;
    discountCents?: number;
    serviceFeeCents?: number;
    serviceFeeMode?: string;
    serviceFeePercent?: number;
    payoutRef?: string;
    note?: string;
  }) => post<{ payout: CourierPayout }>('/api/courier', body),

  suppliers: () => get<{ suppliers: Supplier[] }>('/api/suppliers'),
  createSupplier: (body: Record<string, unknown>) => post<{ supplier: Supplier }>('/api/suppliers', body),
  addSupplierPayment: (id: number, body: { amountCents: number; method?: string; note?: string }) =>
    post<{ ok: boolean }>(`/api/suppliers/${id}/payments`, body),

  purchases: (limit = 100) =>
    get<{ purchases: Purchase[]; totals: { count: number; totalCents: number; dueCents: number } }>(
      `/api/purchases?limit=${limit}`,
    ),
  createPurchase: (body: Record<string, unknown>) => post<{ purchase: Purchase }>('/api/purchases', body),

  expenses: (limit = 150) =>
    get<{ expenses: Expense[]; totals: { count: number; totalCents: number } }>(`/api/expenses?limit=${limit}`),
  createExpense: (body: Record<string, unknown>) => post<{ expense: Expense }>('/api/expenses', body),

  dashboard: (range: RangeKey) => get<DashboardData>(`/api/dashboard?range=${range}`),

  backup: () => get<BackupFile>('/api/backup'),
  restoreBackup: (payload: BackupFile) => post<{ ok: boolean; rows: number }>('/api/backup/restore', payload),
};
