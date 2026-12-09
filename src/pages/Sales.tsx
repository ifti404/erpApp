import { useEffect, useState } from 'react';
import { api, type CourierOrder, type Sale, type SalesRange } from '../api';
import { formatDate, formatDateTime, money, parseAmount, paymentLabel, whatsappLink } from '../format';
import { useApi } from '../hooks';
import { navigate } from '../router';
import { Empty, Field, Icon, Modal, PageHeader, Segmented, Spinner, Stat } from '../ui';
import { DELIVERY_METHODS } from './Sell';

const RANGE_OPTIONS: { value: SalesRange; label: string }[] = [
  { value: 'all', label: 'All' },
  { value: 'today', label: 'Today' },
  { value: '7d', label: '7 days' },
  { value: '30d', label: '30 days' },
];

type View = 'orders' | 'couriers';

export default function SalesPage() {
  const [view, setView] = useState<View>('orders');

  return (
    <div className="page">
      <PageHeader
        title="Sales"
        subtitle="Every order you record, and the cash-on-delivery money your couriers still owe you."
        actions={
          <button className="btn btn-primary" type="button" onClick={() => navigate('/sell')}>
            <Icon name="plus" size={16} /> Create sale
          </button>
        }
      />

      <div className="toolbar">
        <Segmented
          value={view}
          options={[
            { value: 'orders', label: 'Orders' },
            { value: 'couriers', label: 'Courier payouts' },
          ]}
          onChange={setView}
        />
      </div>

      {view === 'orders' ? <OrdersView /> : <CourierView />}
    </div>
  );
}

function OrdersView() {
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [days, setDays] = useState<SalesRange>('all');
  const [delivery, setDelivery] = useState('');
  const [selected, setSelected] = useState<Sale | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setSearch(query.trim()), 250);
    return () => clearTimeout(timer);
  }, [query]);

  const { data, error, loading, reload } = useApi(
    () => api.sales({ q: search, days, delivery, limit: 200 }),
    [search, days, delivery],
  );

  const sales = data?.sales ?? [];
  const summary = data?.summary;

  return (
    <>
      <div className="stat-grid">
        <Stat
          label="Orders"
          value={String(summary?.count ?? 0)}
          sub={
            (summary?.reversedCount ?? 0) > 0
              ? `${rangeLabel(days)} · ${summary?.reversedCount} reversed`
              : rangeLabel(days)
          }
        />
        <Stat label="Revenue" value={money(summary?.totalCents ?? 0)} sub="order totals" />
        <Stat
          label="Cash on delivery"
          value={money(summary?.codCents ?? 0)}
          sub="expected back from couriers"
        />
        <Stat label="On credit" value={money(summary?.dueCents ?? 0)} sub="before later payments" />
      </div>

      <div className="filters">
        <div className="search-box">
          <Icon name="search" size={18} />
          <input
            className="search-input"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Order no, phone, customer or product"
            aria-label="Search orders"
          />
        </div>
        <select className="select" value={delivery} onChange={(event) => setDelivery(event.target.value)} aria-label="Delivery method">
          <option value="">All delivery methods</option>
          {DELIVERY_METHODS.map((method) => (
            <option key={method} value={method}>
              {method}
            </option>
          ))}
        </select>
        <Segmented value={days} options={RANGE_OPTIONS} onChange={setDays} />
      </div>

      {error ? <div className="banner banner-error">{error}</div> : null}
      {loading && !data ? <Spinner /> : null}

      <section className="card">
        <div className="card-head">
          <h2>Orders</h2>
          <span className="muted small">{sales.length} shown</span>
        </div>

        {data && sales.length === 0 ? (
          <Empty>
            {search || delivery || days !== 'all'
              ? 'No orders match these filters.'
              : 'No sales yet. Record your first one with Create sale.'}
          </Empty>
        ) : (
          <ul className="plain-list">
            {sales.map((sale) => (
              <li key={sale.id}>
                <button type="button" className="plain-row row-button" onClick={() => setSelected(sale)}>
                  <span className="list-main">
                    <span className="list-title">
                      <span className="order-tag">{sale.orderLabel}</span>
                      {sale.items && sale.items.length > 0
                        ? ` · ${sale.items.map((item) => `${item.name} × ${item.qty}`).join(', ')}`
                        : sale.customerName
                          ? ` · ${sale.customerName}`
                          : ''}
                    </span>
                    <span className="list-sub">
                      {formatDateTime(sale.createdAt)}
                      {sale.customerName ? ` · ${sale.customerName}` : ''}
                      {sale.customerPhone ? ` · ${sale.customerPhone}` : ''}
                      {sale.deliveryMethod ? ` · ${sale.deliveryMethod}` : ''}
                    </span>
                  </span>
                  <span className="row-end">
                    <strong>{money(sale.totalCents)}</strong>
                    {sale.reversedAt ? (
                      <span className="badge badge-bad">
                        {sale.reversalKind === 'returned' ? 'Returned' : 'Voided'}
                      </span>
                    ) : (
                      <span className={`badge badge-${sale.dueCents > 0 ? 'warn' : 'ok'}`}>
                        {sale.dueCents > 0 ? `${money(sale.dueCents)} due` : paymentLabel[sale.paymentMethod] ?? 'Paid'}
                      </span>
                    )}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {selected ? (
        <SaleDetail
          sale={selected}
          onClose={() => setSelected(null)}
          onReversed={() => {
            setSelected(null);
            reload();
          }}
        />
      ) : null}
    </>
  );
}

function rangeLabel(range: SalesRange): string {
  return range === 'today' ? 'today' : range === '7d' ? 'last 7 days' : range === '30d' ? 'last 30 days' : 'all time';
}

function SaleDetail({
  sale,
  onClose,
  onReversed,
}: {
  sale: Sale;
  onClose: () => void;
  onReversed: () => void;
}) {
  const [reversing, setReversing] = useState(false);
  const receipt = whatsappLink(sale.customerPhone, receiptMessage(sale));
  const canReverse = !sale.reversedAt && !sale.payoutId;

  return (
    <>
    <Modal
      title={`${sale.orderLabel} · ${money(sale.totalCents)}`}
      onClose={onClose}
      footer={
        receipt || canReverse ? (
          <div className="modal-actions">
            {receipt ? (
              <a className="btn btn-ghost" href={receipt} target="_blank" rel="noopener noreferrer">
                Send receipt
              </a>
            ) : null}
            {canReverse ? (
              <button type="button" className="btn btn-soft" onClick={() => setReversing(true)}>
                Reverse order
              </button>
            ) : null}
          </div>
        ) : undefined
      }
    >
      {sale.reversedAt ? (
        <div className="banner banner-error">
          {sale.reversalKind === 'returned' ? 'Returned' : 'Voided'} on {formatDateTime(sale.reversedAt)}. Stock was put
          back and this order no longer counts in revenue or profit.
          {sale.reversalNote ? ` Note: ${sale.reversalNote}` : ''}
        </div>
      ) : null}
      <p className="muted small">{formatDateTime(sale.createdAt)}</p>
      <p className="muted small">
        Customer: {sale.customerName || '—'}
        {sale.customerPhone ? ` · ${sale.customerPhone}` : ''}
      </p>
      {sale.customerAddress ? <p className="muted small">Address: {sale.customerAddress}</p> : null}
      {sale.deliveryMethod ? <p className="muted small">Delivery: {sale.deliveryMethod}</p> : null}

      <ul className="plain-list tight">
        {(sale.items ?? []).map((item, index) => (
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
          <span>Subtotal</span>
          <span>{money(sale.subtotalCents)}</span>
        </div>
        {sale.discountCents > 0 ? (
          <div className="summary-row">
            <span>Discount</span>
            <span>− {money(sale.discountCents)}</span>
          </div>
        ) : null}
        <div className="summary-row">
          <span>Total</span>
          <strong>{money(sale.totalCents)}</strong>
        </div>
        <div className="summary-row">
          <span>Advance paid</span>
          <span>{money(sale.advanceCents)}</span>
        </div>
        <div className="summary-row">
          <span>Cash on delivery</span>
          <span>{money(sale.codCents)}</span>
        </div>
        {sale.dueCents > 0 ? (
          <div className="summary-row">
            <span>Left unpaid</span>
            <strong>{money(sale.dueCents)}</strong>
          </div>
        ) : null}
        <div className="summary-row">
          <span>Profit on this order</span>
          <strong className="text-good">{money(sale.totalCents - sale.costCents)}</strong>
        </div>
      </div>
      <p className="muted small">Profit is before courier fees and shop expenses.</p>

      {sale.codCents > 0 ? (
        <p className="muted small">
          {sale.payoutId ? 'COD for this order is settled with the courier.' : 'COD is still waiting for a courier payout.'}
        </p>
      ) : null}

      {sale.note ? <p className="muted small">Note: {sale.note}</p> : null}

      {canReverse ? (
        <p className="muted small">
          Wrong order, or a parcel that came back? Reverse it to put the stock back and drop it from revenue.
        </p>
      ) : null}
    </Modal>

    {reversing ? (
      <ReverseModal
        sale={sale}
        onClose={() => setReversing(false)}
        onDone={() => {
          setReversing(false);
          onReversed();
        }}
      />
    ) : null}
    </>
  );
}

function receiptMessage(sale: Sale): string {
  return [
    `Receipt ${sale.orderLabel}`,
    ...(sale.items ?? []).map((item) => `${item.name} × ${item.qty} — ${money(item.lineTotalCents)}`),
    `Total: ${money(sale.totalCents)}`,
    sale.discountCents > 0 ? `Discount: −${money(sale.discountCents)}` : '',
    sale.advanceCents > 0 ? `Paid: ${money(sale.advanceCents)}` : '',
    sale.codCents > 0 ? `Cash on delivery: ${money(sale.codCents)}` : '',
    sale.dueCents > 0 ? `Due: ${money(sale.dueCents)}` : '',
    'Thank you.',
  ]
    .filter(Boolean)
    .join('\n');
}

function ReverseModal({ sale, onClose, onDone }: { sale: Sale; onClose: () => void; onDone: () => void }) {
  const [kind, setKind] = useState<'void' | 'returned'>('void');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save() {
    setError('');
    setBusy(true);
    try {
      await api.reverseSale(sale.id, { kind, note });
      onDone();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title={`Reverse ${sale.orderLabel}`}
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Reversing…' : 'Reverse order'}
          </button>
        </div>
      }
    >
      <p className="muted small">
        Every item goes back into stock and {sale.orderLabel} stops counting in revenue and profit. Money already collected
        stays on the customer&apos;s record.
      </p>
      <div className="field">
        <span className="field-label">What happened</span>
        <div className="pay-options">
          {[
            { value: 'void' as const, label: 'Wrong order' },
            { value: 'returned' as const, label: 'Parcel returned' },
          ].map((option) => (
            <button
              key={option.value}
              type="button"
              className={kind === option.value ? 'pay-option active' : 'pay-option'}
              onClick={() => setKind(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>
      <Field label="Note" hint="Optional — what happened.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}

function CourierView() {
  const { data, error, loading, reload } = useApi(() => api.courier(), []);
  const [method, setMethod] = useState<string | null>(null);
  const [flash, setFlash] = useState('');

  useEffect(() => {
    if (!flash) return;
    const timer = setTimeout(() => setFlash(''), 6000);
    return () => clearTimeout(timer);
  }, [flash]);

  const awaiting = data?.awaiting ?? [];
  const methods = data?.methods ?? [];
  const payouts = data?.payouts ?? [];
  const waitingCents = methods.reduce((sum, entry) => sum + entry.codCents, 0);

  return (
    <>
      {flash ? <div className="toast">{flash}</div> : null}
      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="stat-grid">
        <Stat label="Orders to settle" value={String(awaiting.length)} sub="delivered COD orders" />
        <Stat
          label="COD with couriers"
          value={money(waitingCents)}
          tone={waitingCents > 0 ? 'warn' : undefined}
          sub="expected back from couriers"
        />
        <Stat label="Payouts recorded" value={String(payouts.length)} sub="most recent first" />
        <Stat
          label="Return charges paid"
          value={money(data?.returnChargesCents ?? 0)}
          sub="also kept as an expense"
          tone={(data?.returnChargesCents ?? 0) > 0 ? 'info' : undefined}
        />
      </div>

      <section className="card">
        <div className="card-head">
          <h2>Awaiting payout</h2>
          <span className="muted small">COD orders not yet reconciled</span>
        </div>
        {loading && !data ? <Spinner /> : null}
        {data && methods.length === 0 ? (
          <Empty>Nothing waiting. Every COD order has been settled with its courier.</Empty>
        ) : (
          <ul className="plain-list">
            {methods.map((entry) => (
              <li key={entry.method}>
                <div className="plain-row">
                  <span className="list-main">
                    <span className="list-title">{entry.method}</span>
                    <span className="list-sub">
                      {entry.orders} order{entry.orders === 1 ? '' : 's'} waiting
                    </span>
                  </span>
                  <span className="row-end">
                    <strong>{money(entry.codCents)}</strong>
                    <button type="button" className="link-btn" onClick={() => setMethod(entry.method)}>
                      Record payout
                    </button>
                  </span>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Payout history</h2>
          <span className="muted small">Received vs expected</span>
        </div>
        {payouts.length === 0 ? (
          <Empty>No payouts recorded yet.</Empty>
        ) : (
          <ul className="plain-list">
            {payouts.map((payout) => (
              <li key={payout.id} className="plain-row">
                <span className="list-main">
                  <span className="list-title">{payout.method}</span>
                  <span className="list-sub">
                    {formatDate(payout.createdAt)} · {payout.orderCount} order{payout.orderCount === 1 ? '' : 's'} · charge{' '}
                    {money(payout.chargeCents)}
                  </span>
                </span>
                <span className="row-end">
                  <strong>{money(payout.amountCents)}</strong>
                  <span className={`badge badge-${payout.varianceCents === 0 ? 'ok' : payout.varianceCents > 0 ? 'warn' : 'bad'}`}>
                    {payout.varianceCents === 0
                      ? 'Exact'
                      : `${payout.varianceCents > 0 ? '+' : '−'}${money(Math.abs(payout.varianceCents))}`}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>

      {method ? (
        <PayoutModal
          method={method}
          orders={awaiting.filter((order) => order.deliveryMethod === method)}
          onClose={() => setMethod(null)}
          onSaved={(message) => {
            setMethod(null);
            setFlash(message);
            reload();
          }}
        />
      ) : null}
    </>
  );
}

function PayoutModal({
  method,
  orders,
  onClose,
  onSaved,
}: {
  method: string;
  orders: CourierOrder[];
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [picked, setPicked] = useState<Set<string>>(() => new Set(orders.map((order) => order.id)));
  const [amount, setAmount] = useState<string | null>(null);
  const [charge, setCharge] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const selected = orders.filter((order) => picked.has(order.id));
  const expectedCents = selected.reduce((sum, order) => sum + order.codCents, 0);
  const amountCents = amount === null ? expectedCents : Math.max(0, parseAmount(amount) ?? 0);
  const chargeCents = Math.max(0, parseAmount(charge) ?? 0);
  const varianceCents = amountCents + chargeCents - expectedCents;
  const amountInput = amount ?? String(expectedCents / 100);

  function toggle(id: string) {
    setPicked((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
    setAmount(null);
  }

  async function save() {
    setError('');
    if (selected.length === 0) {
      setError('Select at least one order in this payout.');
      return;
    }
    if (amountCents <= 0) {
      setError('Enter the amount the courier sent you.');
      return;
    }
    setBusy(true);
    try {
      await api.createPayout({
        method,
        orderIds: selected.map((order) => order.id),
        amountCents,
        chargeCents,
        note,
      });
      onSaved(`${method} payout recorded · ${money(amountCents)}`);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title={`${method} payout`}
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Record payout'}
          </button>
        </div>
      }
    >
      <p className="muted small">
        Tick the orders this payout covers. Expected is the COD you gave {method} to collect.
      </p>

      <div className="pick-head">
        <span className="muted small">
          {selected.length} of {orders.length} selected
        </span>
        <button
          type="button"
          className="link-btn"
          onClick={() => {
            setPicked(
              selected.length === orders.length ? new Set() : new Set(orders.map((order) => order.id)),
            );
            setAmount(null);
          }}
        >
          {selected.length === orders.length ? 'Clear all' : 'Select all'}
        </button>
      </div>

      <ul className="plain-list tight picker-list">
        {orders.map((order) => (
          <li key={order.id}>
            <label className="plain-row check-row">
              <span className="check-main">
                <input type="checkbox" checked={picked.has(order.id)} onChange={() => toggle(order.id)} />
                <span className="list-main">
                  <span className="list-title">
                    {order.orderLabel}
                    {order.customerName ? ` · ${order.customerName}` : ''}
                  </span>
                  <span className="list-sub">
                    {formatDate(order.createdAt)}
                    {order.customerPhone ? ` · ${order.customerPhone}` : ''}
                  </span>
                </span>
              </span>
              <strong>{money(order.codCents)}</strong>
            </label>
          </li>
        ))}
      </ul>

      <div className="form-grid">
        <Field label="Amount received (৳)" hint="What actually reached you.">
          <input
            className="input"
            inputMode="decimal"
            value={amountInput}
            onChange={(event) => setAmount(event.target.value)}
          />
        </Field>
        <Field label="Courier charge (৳)" hint="Delivery fee they deducted.">
          <input
            className="input"
            inputMode="decimal"
            placeholder="0"
            value={charge}
            onChange={(event) => setCharge(event.target.value)}
          />
        </Field>
      </div>

      <div className="summary-lines">
        <div className="summary-row">
          <span>COD on selected orders</span>
          <strong>{money(expectedCents)}</strong>
        </div>
        <div className="summary-row">
          <span>Received + charge</span>
          <strong>{money(amountCents + chargeCents)}</strong>
        </div>
        <div className="summary-row">
          <span>{varianceCents === 0 ? 'Matches exactly' : varianceCents > 0 ? 'Extra received' : 'Short'}</span>
          <strong className={varianceCents === 0 ? 'text-good' : varianceCents < 0 ? 'text-bad' : ''}>
            {varianceCents === 0 ? money(0) : money(Math.abs(varianceCents))}
          </strong>
        </div>
      </div>

      <Field label="Note" hint="Optional — e.g. payout batch number.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>

      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
