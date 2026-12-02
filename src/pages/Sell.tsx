import { useEffect, useState } from 'react';
import { api, type Customer, type Product } from '../api';
import { money, parseAmount } from '../format';
import { useApi } from '../hooks';
import { Empty, Field, Icon, Modal, PageHeader, Spinner } from '../ui';

export const DELIVERY_METHODS = ['Steadfast', 'Pathao', 'Carrybee', 'Post Office', 'Self Pickup', 'Adib', 'Ifti'];

interface CartLine {
  productId: number;
  name: string;
  priceCents: number;
  qty: number;
  stock: number;
}

export default function SellPage() {
  const { data, error, loading, reload } = useApi(() => api.products(), []);
  const products = data?.products ?? [];
  const [query, setQuery] = useState('');
  const [cart, setCart] = useState<CartLine[]>([]);
  const [checkout, setCheckout] = useState(false);
  const [flash, setFlash] = useState('');

  useEffect(() => {
    if (!flash) return;
    const timer = setTimeout(() => setFlash(''), 6000);
    return () => clearTimeout(timer);
  }, [flash]);

  const search = query.trim().toLowerCase();
  const visible = products.filter(
    (product) =>
      !search ||
      product.name.toLowerCase().includes(search) ||
      (product.sku ?? '').toLowerCase().includes(search) ||
      product.category.toLowerCase().includes(search),
  );

  const subtotal = cart.reduce((sum, line) => sum + line.priceCents * line.qty, 0);
  const units = cart.reduce((sum, line) => sum + line.qty, 0);

  function add(product: Product) {
    if (product.stock <= 0) return;
    const existing = cart.find((line) => line.productId === product.id);
    if (existing && existing.qty >= product.stock) {
      setFlash(`${product.name}: only ${product.stock} in stock`);
      return;
    }
    setCart((lines) => {
      const current = lines.find((line) => line.productId === product.id);
      if (current) {
        return lines.map((line) =>
          line.productId === product.id ? { ...line, qty: line.qty + 1, stock: product.stock } : line,
        );
      }
      return [
        ...lines,
        { productId: product.id, name: product.name, priceCents: product.priceCents, qty: 1, stock: product.stock },
      ];
    });
  }

  function setQty(productId: number, qty: number) {
    setCart((lines) =>
      qty <= 0
        ? lines.filter((line) => line.productId !== productId)
        : lines.map((line) =>
            line.productId === productId ? { ...line, qty: Math.min(qty, line.stock) } : line,
          ),
    );
  }

  return (
    <div className="page">
      <PageHeader title="Sell" subtitle="Tap products to add them to this order." />

      {flash ? <div className="toast">{flash}</div> : null}
      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="pos">
        <section className="card pos-cart">
          <div className="card-head">
            <h2>Current order</h2>
            {cart.length > 0 ? (
              <button type="button" className="link-btn" onClick={() => setCart([])}>
                Clear
              </button>
            ) : null}
          </div>

          {cart.length === 0 ? (
            <Empty>Nothing added yet — pick a product.</Empty>
          ) : (
            <ul className="cart-list">
              {cart.map((line) => (
                <li key={line.productId} className="cart-line">
                  <div className="cart-line-main">
                    <span className="list-title">{line.name}</span>
                    <span className="muted small">
                      {money(line.priceCents)} each
                      {line.qty >= line.stock ? <span className="stock-warning"> · only {line.stock} in stock</span> : null}
                    </span>
                  </div>
                  <div className="stepper">
                    <button type="button" aria-label={`Remove one ${line.name}`} onClick={() => setQty(line.productId, line.qty - 1)}>
                      −
                    </button>
                    <span>{line.qty}</span>
                    <button
                      type="button"
                      aria-label={`Add one ${line.name}`}
                      disabled={line.qty >= line.stock}
                      onClick={() => setQty(line.productId, line.qty + 1)}
                    >
                      +
                    </button>
                  </div>
                  <span className="cart-line-total">{money(line.priceCents * line.qty)}</span>
                </li>
              ))}
            </ul>
          )}

          <div className="cart-foot">
            <div className="cart-total">
              <span className="muted small">
                {units} item{units === 1 ? '' : 's'}
              </span>
              <span className="cart-total-value">{money(subtotal)}</span>
            </div>
            <button
              type="button"
              className="btn btn-primary btn-lg btn-block"
              disabled={cart.length === 0}
              onClick={() => setCheckout(true)}
            >
              Continue to checkout
            </button>
          </div>
        </section>

        <section className="pos-catalog">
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
          {data && visible.length === 0 ? (
            <Empty>
              {products.length === 0 ? 'No products yet — add some in Products.' : `Nothing matches “${query}”.`}
            </Empty>
          ) : null}

          <div className="product-grid">
            {visible.map((product) => (
              <button
                type="button"
                key={product.id}
                className="product-tile"
                onClick={() => add(product)}
                disabled={product.stock <= 0}
              >
                <span className="product-name">{product.name}</span>
                {product.sku ? <span className="product-sku">{product.sku}</span> : null}
                <span className="product-price">{money(product.priceCents)}</span>
                <span
                  className={`product-stock${
                    product.stock <= 0 ? ' is-out' : product.stock <= product.lowStock ? ' is-low' : ''
                  }`}
                >
                  {product.stock <= 0 ? 'Out of stock' : `${product.stock} in stock`}
                </span>
              </button>
            ))}
          </div>
        </section>
      </div>

      {checkout ? (
        <Checkout
          cart={cart}
          subtotal={subtotal}
          onClose={() => setCheckout(false)}
          onDone={(label, total) => {
            setCheckout(false);
            setCart([]);
            setQuery('');
            setFlash(`Order ${label} recorded · ${money(total)}`);
            reload();
          }}
        />
      ) : null}
    </div>
  );
}

function Checkout({
  cart,
  subtotal,
  onClose,
  onDone,
}: {
  cart: CartLine[];
  subtotal: number;
  onClose: () => void;
  onDone: (orderLabel: string, total: number) => void;
}) {
  const [discount, setDiscount] = useState('');
  const [delivery, setDelivery] = useState(DELIVERY_METHODS[0]);
  const [advance, setAdvance] = useState('');
  const [codOverride, setCodOverride] = useState<string | null>(null);
  const [note, setNote] = useState('');
  const [customerQuery, setCustomerQuery] = useState('');
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [selected, setSelected] = useState<Customer | null>(null);
  const [creating, setCreating] = useState(false);
  const [newName, setNewName] = useState('');
  const [newPhone, setNewPhone] = useState('');
  const [newAddress, setNewAddress] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    const timer = setTimeout(() => {
      api
        .customers(customerQuery)
        .then((result) => {
          if (alive) setCustomers(result.customers);
        })
        .catch(() => undefined);
    }, 200);
    return () => {
      alive = false;
      clearTimeout(timer);
    };
  }, [customerQuery]);

  const discountCents = Math.min(parseAmount(discount) ?? 0, subtotal);
  const total = Math.max(0, subtotal - discountCents);
  const advanceCents = Math.min(total, Math.max(0, parseAmount(advance) ?? 0));
  const defaultCodCents = Math.max(0, total - advanceCents);
  const codCents =
    codOverride === null
      ? defaultCodCents
      : Math.min(defaultCodCents, Math.max(0, parseAmount(codOverride) ?? 0));
  const dueCents = Math.max(0, total - advanceCents - codCents);
  const codInput = codOverride ?? String(defaultCodCents / 100);

  async function submit() {
    setError('');
    const payload: Record<string, unknown> = {
      items: cart.map((line) => ({ productId: line.productId, qty: line.qty })),
      deliveryMethod: delivery,
      discountCents,
      advanceCents,
      codCents,
      note,
    };

    if (selected) payload.customerId = selected.id;
    else payload.customer = { name: newName, phone: newPhone, address: newAddress };

    setBusy(true);
    try {
      const result = await api.createSale(payload);
      onDone(result.sale.orderLabel, total);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="Checkout"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={submit} disabled={busy}>
            {busy ? 'Saving…' : `Record order · ${money(total)}`}
          </button>
        </div>
      }
    >
      <ul className="plain-list tight">
        {cart.map((line) => (
          <li key={line.productId} className="plain-row">
            <span className="list-title">
              {line.name} <span className="muted">× {line.qty}</span>
            </span>
            <strong>{money(line.priceCents * line.qty)}</strong>
          </li>
        ))}
      </ul>

      <Field label="Customer" hint="Optional. Leave the fields empty and the order is saved as CUS-<order number>.">
        <div className="customer-picker">
          {selected ? (
            <div className="picked">
              <div>
                <strong>{selected.name}</strong>
                <div className="muted small">{selected.phone || 'No phone'}</div>
              </div>
              <button type="button" className="link-btn" onClick={() => setSelected(null)}>
                Change
              </button>
            </div>
          ) : creating ? (
            <div className="stack">
              <input
                className="input"
                value={newName}
                onChange={(event) => setNewName(event.target.value)}
                placeholder="Name"
                aria-label="Customer name"
              />
              <input
                className="input"
                inputMode="tel"
                value={newPhone}
                onChange={(event) => setNewPhone(event.target.value)}
                placeholder="Phone"
                aria-label="Customer phone"
              />
              <input
                className="input"
                value={newAddress}
                onChange={(event) => setNewAddress(event.target.value)}
                placeholder="Address"
                aria-label="Customer address"
              />
              <button type="button" className="link-btn" onClick={() => setCreating(false)}>
                Back to search
              </button>
            </div>
          ) : (
            <>
              <input
                className="input"
                value={customerQuery}
                onChange={(event) => setCustomerQuery(event.target.value)}
                placeholder="Search name or phone"
                aria-label="Search customers"
              />
              <ul className="plain-list tight picker-list">
                {customers.slice(0, 6).map((customer) => (
                  <li key={customer.id}>
                    <button type="button" className="plain-row row-button" onClick={() => setSelected(customer)}>
                      <span className="list-title">{customer.name}</span>
                      <span className="muted small">{customer.phone || '—'}</span>
                      <span className="row-end">
                        {(customer.balanceCents ?? 0) > 0 ? (
                          <span className="badge badge-warn">owes {money(customer.balanceCents ?? 0)}</span>
                        ) : null}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
              <button type="button" className="link-btn" onClick={() => setCreating(true)}>
                + New customer
              </button>
            </>
          )}
        </div>
      </Field>

      <div className="form-grid">
        <Field label="Delivery method">
          <select className="select" value={delivery} onChange={(event) => setDelivery(event.target.value)}>
            {DELIVERY_METHODS.map((option) => (
              <option key={option} value={option}>
                {option}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Discount (৳)" hint="Taken off the total.">
          <input
            className="input"
            inputMode="decimal"
            placeholder="0"
            value={discount}
            onChange={(event) => setDiscount(event.target.value)}
          />
        </Field>
      </div>

      <div className="form-grid">
        <Field label="Advance paid now (৳)" hint="Paid to you before delivery.">
          <div className="stack">
            <input
              className="input"
              inputMode="decimal"
              placeholder="0"
              value={advance}
              onChange={(event) => {
                setAdvance(event.target.value);
                setCodOverride(null);
              }}
            />
            <button
              type="button"
              className="link-btn"
              onClick={() => {
                setAdvance(String(total / 100));
                setCodOverride(null);
              }}
            >
              Paid in full
            </button>
          </div>
        </Field>
        <Field label="COD amount (৳)" hint="Collected by the courier. Adjust if needed.">
          <input
            className="input"
            inputMode="decimal"
            value={codInput}
            onChange={(event) => setCodOverride(event.target.value)}
          />
        </Field>
      </div>

      <div className="summary-lines">
        <div className="summary-row">
          <span>Subtotal</span>
          <span>{money(subtotal)}</span>
        </div>
        {discountCents > 0 ? (
          <div className="summary-row">
            <span>Discount</span>
            <span>− {money(discountCents)}</span>
          </div>
        ) : null}
        <div className="summary-row">
          <span>Order total</span>
          <strong>{money(total)}</strong>
        </div>
        <div className="summary-row">
          <span>Advance paid</span>
          <span>{money(advanceCents)}</span>
        </div>
        <div className="summary-row">
          <span>Cash on delivery</span>
          <span>{money(codCents)}</span>
        </div>
        {dueCents > 0 ? (
          <div className="summary-row">
            <span>Left unpaid</span>
            <strong className="text-good">{money(dueCents)}</strong>
          </div>
        ) : null}
      </div>

      {dueCents > 0 && !selected ? (
        <p className="muted small">
          {newName.trim()
            ? `${newName.trim()} will owe ${money(dueCents)} after this order.`
            : `This balance will be tracked as CUS-<order number> so it is not lost.`}
        </p>
      ) : null}

      <Field label="Note" hint="Optional — e.g. delivery instructions.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>

      <p className="muted small">The order number (ORD-01, ORD-02, …) is assigned automatically.</p>

      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
