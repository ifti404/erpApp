import { useEffect, useState } from 'react';
import { api, type Product, type Purchase, type Supplier } from '../api';
import { formatDateTime, money, parseAmount } from '../format';
import { useApi } from '../hooks';
import { Empty, Field, Icon, Modal, PageHeader, Spinner, Stat } from '../ui';

interface DraftLine {
  productId: number;
  name: string;
  qty: number;
  unitCostCents: number;
}

export default function PurchasesPage() {
  const { data, error, loading, reload } = useApi(() => api.purchases(100), []);
  const suppliersApi = useApi(() => api.suppliers(), []);
  const productsApi = useApi(() => api.products(), []);
  const [creating, setCreating] = useState(false);
  const [addingSupplier, setAddingSupplier] = useState(false);
  const [selected, setSelected] = useState<Purchase | null>(null);
  const [paying, setPaying] = useState<Supplier | null>(null);
  const [flash, setFlash] = useState('');

  const purchases = data?.purchases ?? [];
  const suppliers = suppliersApi.data?.suppliers ?? [];
  const products = productsApi.data?.products ?? [];

  const [draft, setDraft] = useState<DraftLine[] | null>(null);

  // The dashboard links here with ?draft=low to start a purchase from low stock.
  // Clearing the query string is what stops it reopening on the next reload.
  useEffect(() => {
    if (products.length === 0) return;
    if (new URLSearchParams(window.location.search).get('draft') !== 'low') return;
    window.history.replaceState({}, '', '/purchases');
    const lines = products
      .filter((product) => product.stock <= product.lowStock)
      .map((product) => ({
        productId: product.id,
        name: product.name,
        qty: Math.max(1, product.lowStock - product.stock),
        unitCostCents: product.costCents,
      }));
    if (lines.length === 0) return;
    setDraft(lines);
    setCreating(true);
  }, [products]);

  // Lifetime totals come from the server: the list is capped at 100 rows.
  const totalCents = data?.totals.totalCents ?? 0;
  const totalCount = data?.totals.count ?? 0;
  const owedCents = data?.totals.dueCents ?? 0;

  function refresh() {
    reload();
    suppliersApi.reload();
    productsApi.reload();
  }

  return (
    <div className="page">
      <PageHeader
        title="Purchases"
        subtitle="Stock you bought from suppliers. Adding a purchase increases stock."
        actions={
          <>
            <button className="btn btn-primary" type="button" onClick={() => setCreating(true)}>
              <Icon name="plus" size={16} /> Create purchase
            </button>
            <button className="btn btn-ghost" type="button" onClick={() => setAddingSupplier(true)}>
              New supplier
            </button>
          </>
        }
      />

      {flash ? <div className="toast">{flash}</div> : null}
      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="stat-grid">
        <Stat label="Purchases" value={money(totalCents)} sub={`${totalCount} record${totalCount === 1 ? '' : 's'}`} />
        <Stat
          label="Owed to suppliers"
          value={money(owedCents)}
          tone={owedCents > 0 ? 'warn' : undefined}
          sub={`${suppliers.length} supplier${suppliers.length === 1 ? '' : 's'}`}
        />
      </div>

      {loading && !data ? <Spinner /> : null}

      <section className="card">
        <div className="card-head">
          <h2>Purchase records</h2>
          <span className="muted small">{purchases.length} shown</span>
        </div>

        {data && purchases.length === 0 ? <Empty>No purchases yet. Record one to add stock.</Empty> : null}

        <ul className="plain-list">
          {purchases.map((purchase) => (
            <li key={purchase.id}>
              <button type="button" className="plain-row row-button" onClick={() => setSelected(purchase)}>
              <span className="list-main">
                <span className="list-title">
                  {(purchase.items ?? []).length > 0
                    ? (purchase.items ?? []).map((item) => `${item.name} × ${item.qty}`).join(', ')
                    : 'Purchase'}
                </span>
                <span className="list-sub">
                  {formatDateTime(purchase.createdAt)}
                  {purchase.supplierName ? ` · ${purchase.supplierName}` : ''}
                </span>
              </span>
              <span className="row-end">
                <strong>{money(purchase.totalCents)}</strong>
                {purchase.dueCents > 0 ? (
                  <span className="badge badge-warn">{money(purchase.dueCents)} owed</span>
                ) : (
                  <span className="badge badge-ok">Paid</span>
                )}
              </span>
              </button>
            </li>
          ))}
        </ul>
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Suppliers</h2>
          <button type="button" className="link-btn" onClick={() => setAddingSupplier(true)}>
            + Add supplier
          </button>
        </div>
        {suppliers.length === 0 ? (
          <Empty>No suppliers yet.</Empty>
        ) : (
          <ul className="plain-list">
            {suppliers.map((supplier) => (
              <li key={supplier.id} className="plain-row">
                <span className="list-main">
                  <span className="list-title">{supplier.name}</span>
                  <span className="list-sub">
                    {supplier.phone || 'No phone'} · {supplier.purchaseCount ?? 0} purchase
                    {(supplier.purchaseCount ?? 0) === 1 ? '' : 's'}
                  </span>
                </span>
                <span className="row-end">
                  {(supplier.owedCents ?? 0) > 0 ? (
                    <>
                      <span className="badge badge-warn">{money(supplier.owedCents ?? 0)} owed</span>
                      <button type="button" className="link-btn" onClick={() => setPaying(supplier)}>
                        Pay
                      </button>
                    </>
                  ) : (
                    <span className="muted small">Settled</span>
                  )}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>

      {creating ? (
        <PurchaseModal
          products={products}
          suppliers={suppliers}
          initialLines={draft ?? undefined}
          onClose={() => {
            setCreating(false);
            setDraft(null);
          }}
          onSaved={(message) => {
            setCreating(false);
            setDraft(null);
            setFlash(message);
            refresh();
          }}
        />
      ) : null}

      {paying ? (
        <SupplierPayModal
          supplier={paying}
          onClose={() => setPaying(null)}
          onSaved={(message) => {
            setPaying(null);
            setFlash(message);
            // The purchase rows and the owed stat are reallocated after a
            // payment, so reload them too, not just the supplier list.
            refresh();
          }}
        />
      ) : null}

      {addingSupplier ? (
        <SupplierModal
          onClose={() => setAddingSupplier(false)}
          onSaved={() => {
            setAddingSupplier(false);
            suppliersApi.reload();
          }}
        />
      ) : null}

      {selected ? (
        <Modal title={`Purchase · ${money(selected.totalCents)}`} onClose={() => setSelected(null)}>
          <p className="muted small">{formatDateTime(selected.createdAt)}</p>
          <p className="muted small">Supplier: {selected.supplierName || '—'}</p>
          <ul className="plain-list tight">
            {(selected.items ?? []).map((item, index) => (
              <li key={`${item.name}-${index}`} className="plain-row">
                <span className="list-title">
                  {item.name} <span className="muted">× {item.qty}</span>
                </span>
                <span>{money(item.lineTotalCents)}</span>
              </li>
            ))}
          </ul>
          <div className="summary-lines">
            <div className="summary-row">
              <span>Total</span>
              <strong>{money(selected.totalCents)}</strong>
            </div>
            <div className="summary-row">
              <span>Paid so far</span>
              <span>{money(selected.totalCents - selected.dueCents)}</span>
            </div>
            {selected.dueCents > 0 ? (
              <div className="summary-row">
                <span>Owed to supplier</span>
                <strong>{money(selected.dueCents)}</strong>
              </div>
            ) : null}
          </div>
          {selected.totalCents - selected.dueCents > selected.paidCents ? (
            <p className="muted small">
              Includes {money(selected.totalCents - selected.dueCents - selected.paidCents)} paid later, applied to the
              oldest purchase first.
            </p>
          ) : null}
          {selected.note ? <p className="muted small">Note: {selected.note}</p> : null}
        </Modal>
      ) : null}
    </div>
  );
}

function PurchaseModal({
  products,
  suppliers,
  initialLines,
  onClose,
  onSaved,
}: {
  products: Product[];
  suppliers: Supplier[];
  initialLines?: DraftLine[];
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [supplierId, setSupplierId] = useState('');
  const [newSupplierName, setNewSupplierName] = useState('');
  const [newSupplierPhone, setNewSupplierPhone] = useState('');
  const [newSupplierAddress, setNewSupplierAddress] = useState('');
  const [productId, setProductId] = useState('');
  const [qty, setQty] = useState('1');
  const [unitCost, setUnitCost] = useState('');
  const [lines, setLines] = useState<DraftLine[]>(initialLines ?? []);
  const [paid, setPaid] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const total = lines.reduce((sum, line) => sum + line.qty * line.unitCostCents, 0);
  const paidCents = paid.trim() === '' ? total : Math.min(total, Math.max(0, parseAmount(paid) ?? 0));
  const dueCents = Math.max(0, total - paidCents);

  function pickProduct(value: string) {
    setProductId(value);
    const product = products.find((entry) => entry.id === Number(value));
    setUnitCost(product ? String(product.costCents / 100) : '');
  }

  function addLine() {
    setError('');
    const product = products.find((entry) => entry.id === Number(productId));
    const units = Math.round(Number(qty));
    if (!product) {
      setError('Choose a product to add.');
      return;
    }
    if (!Number.isFinite(units) || units <= 0) {
      setError('Enter how many units were bought.');
      return;
    }
    const costCents = parseAmount(unitCost) ?? product.costCents;
    setLines((current) => {
      const existing = current.find((line) => line.productId === product.id);
      if (existing) {
        return current.map((line) =>
          line.productId === product.id ? { ...line, qty: line.qty + units, unitCostCents: costCents } : line,
        );
      }
      return [...current, { productId: product.id, name: product.name, qty: units, unitCostCents: costCents }];
    });
    setProductId('');
    setQty('1');
    setUnitCost('');
  }

  async function save() {
    setError('');
    if (lines.length === 0) {
      setError('Add at least one product to the purchase.');
      return;
    }
    setBusy(true);
    try {
      const payload: Record<string, unknown> = {
        items: lines.map((line) => ({ productId: line.productId, qty: line.qty, unitCostCents: line.unitCostCents })),
        paidCents,
        note,
      };
      if (supplierId) payload.supplierId = Number(supplierId);
      else if (newSupplierName.trim()) {
        payload.supplier = { name: newSupplierName, phone: newSupplierPhone, address: newSupplierAddress };
      }
      await api.createPurchase(payload);
      onSaved(`Purchase recorded · ${money(total)}`);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="New purchase"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : `Record purchase · ${money(total)}`}
          </button>
        </div>
      }
    >
      <div className="form-grid">
        <Field label="Supplier">
          <select className="select" value={supplierId} onChange={(event) => setSupplierId(event.target.value)}>
            <option value="">New supplier</option>
            {suppliers.map((supplier) => (
              <option key={supplier.id} value={supplier.id}>
                {supplier.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Paid now (৳)" hint="Leave blank if you paid in full.">
          <input
            className="input"
            inputMode="decimal"
            placeholder={total ? String(total / 100) : '0'}
            value={paid}
            onChange={(event) => setPaid(event.target.value)}
          />
        </Field>
      </div>

      {!supplierId ? (
        <div className="form-grid">
          <Field label="Supplier name" hint="Optional — leave blank for an unnamed purchase.">
            <input className="input" value={newSupplierName} onChange={(event) => setNewSupplierName(event.target.value)} />
          </Field>
          <Field label="Supplier phone">
            <input
              className="input"
              inputMode="tel"
              value={newSupplierPhone}
              onChange={(event) => setNewSupplierPhone(event.target.value)}
            />
          </Field>
          <Field label="Supplier address">
            <input className="input" value={newSupplierAddress} onChange={(event) => setNewSupplierAddress(event.target.value)} />
          </Field>
        </div>
      ) : null}

      <div className="line-editor">
        <div className="form-grid">
          <Field label="Product">
            <select className="select" value={productId} onChange={(event) => pickProduct(event.target.value)}>
              <option value="">Choose a product</option>
              {products.map((product) => (
                <option key={product.id} value={product.id}>
                  {product.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Units">
            <input className="input" inputMode="numeric" value={qty} onChange={(event) => setQty(event.target.value)} />
          </Field>
          <Field label="Cost per unit (৳)">
            <input
              className="input"
              inputMode="decimal"
              value={unitCost}
              onChange={(event) => setUnitCost(event.target.value)}
            />
          </Field>
        </div>
        <button type="button" className="btn btn-soft" onClick={addLine}>
          Add to purchase
        </button>
      </div>

      {lines.length > 0 ? (
        <ul className="plain-list tight">
          {lines.map((line) => (
            <li key={line.productId} className="plain-row">
              <span className="list-title">
                {line.name} <span className="muted">× {line.qty}</span>
              </span>
              <span className="row-end">
                <strong>{money(line.qty * line.unitCostCents)}</strong>
                <button
                  type="button"
                  className="link-btn"
                  onClick={() => setLines((current) => current.filter((entry) => entry.productId !== line.productId))}
                >
                  Remove
                </button>
              </span>
            </li>
          ))}
        </ul>
      ) : (
        <Empty>No products added to this purchase yet.</Empty>
      )}

      <div className="summary-lines">
        <div className="summary-row">
          <span>Total</span>
          <strong>{money(total)}</strong>
        </div>
        <div className="summary-row">
          <span>Paid now</span>
          <span>{money(paidCents)}</span>
        </div>
        {dueCents > 0 ? (
          <div className="summary-row">
            <span>Owed to supplier</span>
            <strong>{money(dueCents)}</strong>
          </div>
        ) : null}
      </div>

      <Field label="Note" hint="Optional.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>

      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}

function SupplierModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save() {
    setError('');
    if (!name.trim()) {
      setError('Supplier name is required.');
      return;
    }
    setBusy(true);
    try {
      await api.createSupplier({ name, phone, address, note });
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="New supplier"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save supplier'}
          </button>
        </div>
      }
    >
      <Field label="Name">
        <input className="input" value={name} onChange={(event) => setName(event.target.value)} autoFocus />
      </Field>
      <Field label="Phone">
        <input className="input" inputMode="tel" value={phone} onChange={(event) => setPhone(event.target.value)} />
      </Field>
      <Field label="Address">
        <input className="input" value={address} onChange={(event) => setAddress(event.target.value)} />
      </Field>
      <Field label="Note" hint="Optional.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}

function SupplierPayModal({
  supplier,
  onClose,
  onSaved,
}: {
  supplier: Supplier;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const owedCents = supplier.owedCents ?? 0;
  const [amount, setAmount] = useState(String(owedCents / 100));
  const [method, setMethod] = useState('cash');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const amountCents = Math.max(0, parseAmount(amount) ?? 0);
  const remainingCents = Math.max(0, owedCents - amountCents);

  async function save() {
    setError('');
    if (amountCents <= 0) {
      setError('Enter an amount greater than zero.');
      return;
    }
    setBusy(true);
    try {
      await api.addSupplierPayment(supplier.id, { amountCents, method, note });
      onSaved(`Paid ${money(amountCents)} to ${supplier.name}`);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title={`Pay ${supplier.name}`}
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save payment'}
          </button>
        </div>
      }
    >
      <p className="muted small">Part payments are fine — whatever is left stays as owed.</p>
      <Field label="Amount paid (৳)">
        <input className="input" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
      </Field>
      <Field label="Paid by">
        <select className="select" value={method} onChange={(event) => setMethod(event.target.value)}>
          <option value="cash">Cash</option>
          <option value="transfer">Transfer</option>
        </select>
      </Field>
      <Field label="Note" hint="Optional.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      <div className="summary-lines">
        <div className="summary-row">
          <span>Owed</span>
          <span>{money(owedCents)}</span>
        </div>
        <div className="summary-row">
          <span>Paying now</span>
          <span>{money(amountCents)}</span>
        </div>
        <div className="summary-row">
          <span>Still owed</span>
          <strong>{money(remainingCents)}</strong>
        </div>
      </div>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
