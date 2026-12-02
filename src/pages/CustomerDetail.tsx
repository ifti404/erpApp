import { useState } from 'react';
import { api } from '../api';
import { formatDateTime, money, parseAmount, paymentLabel, whatsappLink } from '../format';
import { useApi } from '../hooks';
import { navigate } from '../router';
import { Empty, Field, Icon, Modal, Spinner, Stat } from '../ui';

export default function CustomerDetailPage({ id }: { id: number }) {
  const { data, error, loading, reload } = useApi(() => api.customer(id), [id]);
  const [paying, setPaying] = useState(false);
  const [editing, setEditing] = useState(false);

  if (!data) {
    return (
      <div className="page">
        {error ? (
          <>
            <div className="banner banner-error">{error}</div>
            <button type="button" className="btn btn-ghost" onClick={() => navigate('/customers')}>
              Back to customers
            </button>
          </>
        ) : (
          <Spinner />
        )}
      </div>
    );
  }

  const customer = data.customer;
  const reminder = whatsappLink(
    customer.phone,
    `Hello ${customer.name}, a payment reminder: ${money(data.balanceCents)} is outstanding${
      data.overdueCents > 0 ? ` (${money(data.overdueCents)} of it over 30 days old)` : ''
    }. Thank you.`,
  );

  return (
    <div className="page">
      <button type="button" className="back-btn" onClick={() => navigate('/customers')}>
        <Icon name="back" size={16} /> Customers
      </button>

      <div className="page-head">
        <div>
          <h1>{customer.name}</h1>
          <p className="page-sub">
            {customer.phone ? (
              <a className="phone-link" href={`tel:${customer.phone}`}>
                {customer.phone}
              </a>
            ) : (
              'No phone'
            )}
            {customer.address ? ` · ${customer.address}` : ''}
          </p>
        </div>
        <div className="page-actions">
          {reminder ? (
            <a className="btn btn-ghost" href={reminder} target="_blank" rel="noopener noreferrer">
              Remind
            </a>
          ) : null}
          <button type="button" className="btn btn-soft" onClick={() => setEditing(true)}>
            Edit
          </button>
          <button type="button" className="btn btn-primary" onClick={() => setPaying(true)} disabled={data.balanceCents <= 0}>
            Record payment
          </button>
        </div>
      </div>

      {error ? <div className="banner banner-error">{error}</div> : null}
      {loading ? <span className="muted small">Updating…</span> : null}

      <div className="stat-grid">
        <Stat
          label="Outstanding"
          value={money(data.balanceCents)}
          tone={data.balanceCents > 0 ? 'warn' : undefined}
          sub={customer.note || undefined}
        />
        <Stat label="Overdue 30+ days" value={money(data.overdueCents)} tone={data.overdueCents > 0 ? 'bad' : undefined} />
        <Stat label="Credit given" value={money(data.creditTotalCents)} sub="before later payments" />
        <Stat label="Payments received" value={money(data.paidCents)} tone="good" />
      </div>

      <section className="card">
        <div className="card-head">
          <h2>Sales</h2>
          <span className="muted small">Most recent first</span>
        </div>
        {data.sales.length === 0 ? (
          <Empty>No sales recorded for this customer yet.</Empty>
        ) : (
          <ul className="plain-list">
            {data.sales.map((sale) => (
              <li key={sale.id} className="plain-row">
                <span className="list-main">
                  <span className="list-title">
                    {sale.orderLabel ? `${sale.orderLabel} · ` : ''}
                    {sale.items && sale.items.length > 0
                      ? sale.items.map((item) => `${item.name} × ${item.qty}`).join(', ')
                      : 'Sale'}
                  </span>
                  <span className="list-sub">{formatDateTime(sale.createdAt)}</span>
                </span>
                <span className="row-end">
                  <strong>{money(sale.totalCents)}</strong>
                  {sale.reversedAt ? (
                    <span className="badge badge-bad">
                      {sale.reversalKind === 'returned' ? 'Returned' : 'Voided'}
                    </span>
                  ) : (
                    <span className={`badge badge-${sale.paymentMethod === 'credit' ? 'warn' : 'ok'}`}>
                      {paymentLabel[sale.paymentMethod]}
                    </span>
                  )}
                  {!sale.reversedAt && sale.paymentMethod === 'credit' && (sale.outstandingCents ?? 0) > 0 ? (
                    <span className="muted small">{money(sale.outstandingCents ?? 0)} unpaid</span>
                  ) : null}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Payments received</h2>
        </div>
        {data.payments.length === 0 ? (
          <Empty>No payments yet.</Empty>
        ) : (
          <ul className="plain-list">
            {data.payments.map((payment) => (
              <li key={payment.id} className="plain-row">
                <span className="list-main">
                  <span className="list-title">{payment.method === 'transfer' ? 'Transfer' : 'Cash'}</span>
                  <span className="list-sub">{formatDateTime(payment.createdAt)}{payment.note ? ` · ${payment.note}` : ''}</span>
                </span>
                <strong className="text-good">+ {money(payment.amountCents)}</strong>
              </li>
            ))}
          </ul>
        )}
      </section>

      {paying ? (
        <PaymentModal
          customerId={customer.id}
          balanceCents={data.balanceCents}
          onClose={() => setPaying(false)}
          onSaved={() => {
            setPaying(false);
            reload();
          }}
        />
      ) : null}

      {editing ? (
        <EditCustomerModal
          customer={{ name: customer.name, phone: customer.phone, address: customer.address, note: customer.note }}
          onClose={() => setEditing(false)}
          onSaved={() => {
            setEditing(false);
            reload();
          }}
          id={customer.id}
        />
      ) : null}
    </div>
  );
}

function PaymentModal({
  customerId,
  balanceCents,
  onClose,
  onSaved,
}: {
  customerId: number;
  balanceCents: number;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [amount, setAmount] = useState(String(balanceCents / 100));
  const [method, setMethod] = useState('cash');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save(customerId: number) {
    setError('');
    const cents = parseAmount(amount);
    if (!cents || cents <= 0) {
      setError('Enter an amount greater than zero.');
      return;
    }
    setBusy(true);
    try {
      await api.addPayment(customerId, { amountCents: cents, method, note });
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <PaymentModalInner
      amount={amount}
      setAmount={setAmount}
      method={method}
      setMethod={setMethod}
      note={note}
      setNote={setNote}
      error={error}
      busy={busy}
      customerId={customerId}
      onClose={onClose}
      onSubmit={save}
    />
  );
}

function PaymentModalInner({
  amount,
  setAmount,
  method,
  setMethod,
  note,
  setNote,
  error,
  busy,
  customerId,
  onClose,
  onSubmit,
}: {
  amount: string;
  setAmount: (value: string) => void;
  method: string;
  setMethod: (value: string) => void;
  note: string;
  setNote: (value: string) => void;
  error: string;
  busy: boolean;
  customerId: number;
  onClose: () => void;
  onSubmit: (customerId: number) => void;
}) {
  return (
    <Modal
      title="Record payment"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={() => onSubmit(customerId)} disabled={busy}>
            {busy ? 'Saving…' : 'Save payment'}
          </button>
        </div>
      }
    >
      <Field label="Amount received (৳)">
        <input className="input" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
      </Field>
      <div className="field">
        <span className="field-label">Received as</span>
        <div className="pay-options">
          {[
            { value: 'cash', label: 'Cash' },
            { value: 'transfer', label: 'Transfer' },
          ].map((option) => (
            <button
              key={option.value}
              type="button"
              className={method === option.value ? 'pay-option active' : 'pay-option'}
              onClick={() => setMethod(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>
      <Field label="Note" hint="Optional.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}

function EditCustomerModal({
  id,
  customer,
  onClose,
  onSaved,
}: {
  id: number;
  customer: { name: string; phone: string; address: string; note: string };
  onClose: () => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState(customer.name);
  const [phone, setPhone] = useState(customer.phone);
  const [address, setAddress] = useState(customer.address);
  const [note, setNote] = useState(customer.note);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save() {
    setError('');
    if (!name.trim()) {
      setError('Customer name is required.');
      return;
    }
    setBusy(true);
    try {
      await api.updateCustomer(id, { name, phone, address, note });
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="Edit customer"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save changes'}
          </button>
        </div>
      }
    >
      <Field label="Name">
        <input className="input" value={name} onChange={(event) => setName(event.target.value)} />
      </Field>
      <Field label="Phone">
        <input className="input" inputMode="tel" value={phone} onChange={(event) => setPhone(event.target.value)} />
      </Field>
      <Field label="Address">
        <input className="input" value={address} onChange={(event) => setAddress(event.target.value)} />
      </Field>
      <Field label="Note">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
