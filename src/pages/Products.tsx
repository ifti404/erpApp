import { useEffect, useState } from 'react';
import { api, type Movement, type Product } from '../api';
import { formatDate, money, parseAmount } from '../format';
import { useApi } from '../hooks';
import { Empty, Field, Icon, Modal, PageHeader, Spinner } from '../ui';

export default function ProductsPage() {
  // Include inactive products, otherwise unticking "Available for sale"
  // makes the product disappear with no way to bring it back.
  const { data, error, loading, reload } = useApi(() => api.products(true), []);
  const slow = useApi(() => api.slowMovers(60), []);
  const profit = useApi(() => api.productProfit(30), []);
  const [query, setQuery] = useState('');
  const [editing, setEditing] = useState<Product | 'new' | null>(null);
  const [stocktaking, setStocktaking] = useState(false);
  const [flash, setFlash] = useState('');

  const products = data?.products ?? [];
  const search = query.trim().toLowerCase();
  const visible = products.filter(
    (product) =>
      !search ||
      product.name.toLowerCase().includes(search) ||
      (product.sku ?? '').toLowerCase().includes(search) ||
      product.category.toLowerCase().includes(search),
  );

  useEffect(() => {
    if (!flash) return;
    const timer = setTimeout(() => setFlash(''), 6000);
    return () => clearTimeout(timer);
  }, [flash]);

  return (
    <div className="page">
      <PageHeader
        title="Products"
        subtitle="Prices, SKU, stock and what each item costs you."
        actions={
          <>
            <button className="btn btn-ghost" type="button" onClick={() => setStocktaking(true)}>
              Stocktake
            </button>
            <button className="btn btn-primary" type="button" onClick={() => setEditing('new')}>
              <Icon name="plus" size={16} /> Add product
            </button>
          </>
        }
      />

      {flash ? <div className="toast">{flash}</div> : null}
      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="search-box">
        <Icon name="search" size={18} />
        <input
          className="search-input"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Search name, SKU or category"
          aria-label="Search products"
        />
      </div>

      {loading && !data ? <Spinner /> : null}

      <section className="card">
        <div className="card-head">
          <h2>Products</h2>
          <span className="muted small">{visible.length} shown</span>
        </div>

        {data && visible.length === 0 ? (
          <Empty>
            {products.length === 0 ? 'No products yet. Add your first one.' : `Nothing matches “${query}”.`}
          </Empty>
        ) : (
          <ul className="plain-list">
            {visible.map((product) => (
              <li key={product.id}>
                <button type="button" className="plain-row row-button" onClick={() => setEditing(product)}>
                  <span className="list-main">
                    <span className="list-title">{product.name}</span>
                    <span className="list-sub">
                      {product.active ? '' : 'Inactive · '}
                      {product.sku ? <span className="sku-tag">{product.sku}</span> : null}
                      {product.sku ? ' · ' : ''}
                      {product.category || 'Uncategorised'} · {money(product.priceCents)}
                      {product.costCents > 0 ? ` · cost ${money(product.costCents)}` : ''}
                    </span>
                  </span>
                  <span className={`badge ${product.stock <= 0 ? 'badge-bad' : product.stock <= product.lowStock ? 'badge-warn' : 'badge-ok'}`}>
                    {product.stock <= 0 ? 'Out of stock' : `${product.stock} in stock`}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Profit by product</h2>
          <span className="muted small">Last 30 days</span>
        </div>
        {profit.loading && !profit.data ? <Spinner /> : null}
        {profit.error ? <div className="banner banner-error">{profit.error}</div> : null}
        {profit.data && profit.data.products.length === 0 ? <Empty>No sales in the last 30 days.</Empty> : null}
        {profit.data && profit.data.products.length > 0 ? (
          <ul className="plain-list">
            {profit.data.products.map((row) => (
              <li key={row.name} className="plain-row">
                <span className="list-main">
                  <span className="list-title">{row.name}</span>
                  <span className="list-sub">
                    {row.qty} sold · {money(row.revenueCents)} revenue
                  </span>
                </span>
                <span className="row-end">
                  <strong className={row.profitCents >= 0 ? 'text-good' : 'text-bad'}>{money(row.profitCents)}</strong>
                  <span className="muted small">profit</span>
                </span>
              </li>
            ))}
          </ul>
        ) : null}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Not selling</h2>
          <span className="muted small">No sales in 60 days</span>
        </div>
        {slow.loading && !slow.data ? <Spinner /> : null}
        {slow.error ? <div className="banner banner-error">{slow.error}</div> : null}
        {slow.data && slow.data.products.length === 0 ? (
          <Empty>Everything with stock is still selling.</Empty>
        ) : null}
        {slow.data && slow.data.products.length > 0 ? (
          <ul className="plain-list">
            {slow.data.products.map((product) => (
              <li key={product.id} className="plain-row">
                <span className="list-main">
                  <span className="list-title">{product.name}</span>
                  <span className="list-sub">
                    {product.stock} in stock ·{' '}
                    {product.lastSoldAt ? `last sold ${formatDate(product.lastSoldAt)}` : 'never sold'}
                  </span>
                </span>
                <span className="row-end">
                  <strong>{money(product.valueCents)}</strong>
                  <span className="muted small">tied up</span>
                </span>
              </li>
            ))}
          </ul>
        ) : null}
      </section>

      {editing ? (
        <ProductModal
          key={editing === 'new' ? 'new' : editing.id}
          product={editing === 'new' ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            reload();
            slow.reload();
          }}
          onStockChanged={() => {
            reload();
            slow.reload();
          }}
        />
      ) : null}

      {stocktaking ? (
        <StocktakeModal
          products={products}
          onClose={() => setStocktaking(false)}
          onSaved={(updated) => {
            setStocktaking(false);
            setFlash(updated > 0 ? `Stocktake saved · ${updated} product${updated === 1 ? '' : 's'} adjusted` : 'Stocktake closed — nothing had changed.');
            reload();
            slow.reload();
          }}
        />
      ) : null}
    </div>
  );
}

function ProductModal({
  product,
  onClose,
  onSaved,
  onStockChanged,
}: {
  product: Product | null;
  onClose: () => void;
  onSaved: () => void;
  onStockChanged: () => void;
}) {
  const [name, setName] = useState(product?.name ?? '');
  const [sku, setSku] = useState(product?.sku ?? '');
  const [category, setCategory] = useState(product?.category ?? '');
  const [price, setPrice] = useState(product ? String(product.priceCents / 100) : '');
  const [cost, setCost] = useState(product && product.costCents ? String(product.costCents / 100) : '');
  const [openingStock, setOpeningStock] = useState('');
  const [lowStock, setLowStock] = useState(product ? String(product.lowStock) : '5');
  const [active, setActive] = useState(product ? product.active === 1 : true);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const [stockQty, setStockQty] = useState('');
  const [stockCost, setStockCost] = useState('');
  const [supplier, setSupplier] = useState('');
  const [movements, setMovements] = useState<Movement[] | null>(null);
  const [stockBusy, setStockBusy] = useState(false);
  const [stockNow, setStockNow] = useState(product?.stock ?? 0);

  useEffect(() => {
    if (!product) return;
    let alive = true;
    api
      .movements(product.id)
      .then((result) => {
        if (alive) setMovements(result.movements);
      })
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [product]);

  async function save() {
    setError('');
    const priceCents = parseAmount(price) ?? 0;
    if (!name.trim()) {
      setError('Product name is required.');
      return;
    }
    setBusy(true);
    try {
      if (product) {
        await api.updateProduct(product.id, {
          name,
          sku,
          category,
          priceCents,
          costCents: parseAmount(cost) ?? 0,
          lowStock: Number(lowStock) || 0,
          active,
        });
      } else {
        await api.createProduct({
          name,
          sku,
          category,
          priceCents,
          costCents: parseAmount(cost) ?? 0,
          stock: Number(openingStock) || 0,
          lowStock: Number(lowStock) || 0,
        });
      }
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  async function addStock() {
    if (!product) return;
    setError('');
    const qty = Number(stockQty);
    if (!qty) {
      setError('Enter how many units to add.');
      return;
    }
    setStockBusy(true);
    try {
      const result = await api.addStock(product.id, {
        qtyDelta: Math.round(qty),
        unitCostCents: parseAmount(stockCost) ?? undefined,
        supplier,
      });
      setStockQty('');
      setStockCost('');
      setSupplier('');
      const refreshed = await api.movements(product.id);
      setMovements(refreshed.movements);
      if (result.product) setStockNow(result.product.stock);
      // Refresh the list behind the dialog, but keep the dialog open so stock
      // can be added again or the rest of the product edited.
      onStockChanged();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setStockBusy(false);
    }
  }

  return (
    <Modal
      title={product ? product.name : 'New product'}
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save product'}
          </button>
        </div>
      }
    >
      <div className="form-grid">
        <Field label="Name">
          <input className="input" value={name} onChange={(event) => setName(event.target.value)} />
        </Field>
        <Field label="SKU" hint="Optional — your own item code, e.g. TSH-01.">
          <input className="input" value={sku} onChange={(event) => setSku(event.target.value)} />
        </Field>
        <Field label="Category">
          <input className="input" value={category} onChange={(event) => setCategory(event.target.value)} />
        </Field>
        <Field label="Selling price (৳)">
          <input className="input" inputMode="decimal" value={price} onChange={(event) => setPrice(event.target.value)} />
        </Field>
        <Field label="Cost price (৳)" hint="Used to work out profit.">
          <input className="input" inputMode="decimal" value={cost} onChange={(event) => setCost(event.target.value)} />
        </Field>
        {!product ? (
          <Field label="Opening stock">
            <input
              className="input"
              inputMode="numeric"
              value={openingStock}
              onChange={(event) => setOpeningStock(event.target.value)}
            />
          </Field>
        ) : null}
        <Field label="Low stock alert at">
          <input className="input" inputMode="numeric" value={lowStock} onChange={(event) => setLowStock(event.target.value)} />
        </Field>
      </div>

      {product ? (
        <label className="checkbox-row">
          <input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />
          <span>Available for sale</span>
        </label>
      ) : null}

      {product ? (
        <div className="panel">
          <div className="panel-head">
            <h3>Stock in</h3>
            <span className={`badge ${stockNow <= 0 ? 'badge-bad' : 'badge-ok'}`}>{stockNow} in stock</span>
          </div>
          <div className="form-grid">
            <Field label="Units" hint="Negative corrects a mistake; stock can never go below zero.">
              <input
                className="input"
                inputMode="numeric"
                placeholder="e.g. 24"
                value={stockQty}
                onChange={(event) => setStockQty(event.target.value)}
              />
            </Field>
            <Field label="Cost per unit (৳)">
              <input
                className="input"
                inputMode="decimal"
                value={stockCost}
                onChange={(event) => setStockCost(event.target.value)}
              />
            </Field>
            <Field label="Supplier">
              <input className="input" value={supplier} onChange={(event) => setSupplier(event.target.value)} />
            </Field>
          </div>
          <button type="button" className="btn btn-soft" onClick={addStock} disabled={stockBusy}>
            {stockBusy ? 'Updating…' : 'Add to stock'}
          </button>

          {movements && movements.length > 0 ? (
            <div className="movements">
              <h4>Recent stock movements</h4>
              <ul className="plain-list tight">
                {movements.map((movement) => (
                  <li key={movement.id} className="plain-row">
                    <span className="list-title">
                      {movement.qty_delta > 0 ? `+${movement.qty_delta}` : movement.qty_delta}{' '}
                      <span className="muted small">{movement.reason.replace('_', ' ')}</span>
                    </span>
                    <span className="muted small">{movement.supplier || formatDate(movement.created_at)}</span>
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
        </div>
      ) : null}

      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}

function StocktakeModal({
  products,
  onClose,
  onSaved,
}: {
  products: Product[];
  onClose: () => void;
  onSaved: (updated: number) => void;
}) {
  const [counts, setCounts] = useState<Record<number, string>>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const changes = products
    .map((product) => {
      const raw = counts[product.id];
      if (raw === undefined || raw.trim() === '') return null;
      const counted = Math.round(Number(raw));
      if (!Number.isFinite(counted) || counted < 0) return null;
      if (counted === product.stock) return null;
      return { product, counted, delta: counted - product.stock };
    })
    .filter((entry): entry is { product: Product; counted: number; delta: number } => entry !== null);

  async function save() {
    setError('');
    if (changes.length === 0) {
      onSaved(0);
      return;
    }
    setBusy(true);
    try {
      const result = await api.stocktake(changes.map((entry) => ({ productId: entry.product.id, counted: entry.counted })));
      onSaved(result.updated);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="Stocktake"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : `Apply ${changes.length} change${changes.length === 1 ? '' : 's'}`}
          </button>
        </div>
      }
    >
      <p className="muted small">
        Count what is on the shelf and type it in. Differences are posted as a stocktake adjustment, so sales history stays
        untouched.
      </p>

      {products.length === 0 ? (
        <Empty>No products to count yet.</Empty>
      ) : (
        <ul className="plain-list stocktake-list">
          {products.map((product) => {
            const raw = counts[product.id] ?? '';
            const counted = raw.trim() === '' ? null : Math.round(Number(raw));
            const delta = counted === null || !Number.isFinite(counted) ? null : counted - product.stock;
            return (
              <li key={product.id} className="plain-row stocktake-row">
                <span className="list-main">
                  <span className="list-title">{product.name}</span>
                  <span className="list-sub">
                    {product.sku ? `${product.sku} · ` : ''}on record {product.stock}
                  </span>
                </span>
                <span className="stocktake-input">
                  <input
                    className="input"
                    inputMode="numeric"
                    placeholder={String(product.stock)}
                    value={raw}
                    aria-label={`Counted quantity for ${product.name}`}
                    onChange={(event) => setCounts((current) => ({ ...current, [product.id]: event.target.value }))}
                  />
                  {delta !== null && delta !== 0 ? (
                    <span className={`badge badge-${delta > 0 ? 'ok' : 'warn'}`}>
                      {delta > 0 ? `+${delta}` : delta}
                    </span>
                  ) : null}
                </span>
              </li>
            );
          })}
        </ul>
      )}

      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
