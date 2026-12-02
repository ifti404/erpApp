import { useEffect, useState } from 'react';
import { api } from '../api';
import { money } from '../format';
import { useApi } from '../hooks';
import { navigate } from '../router';
import { Empty, Field, Icon, Modal, PageHeader, Spinner } from '../ui';

export default function CustomersPage() {
  const [query, setQuery] = useState('');
  const [term, setTerm] = useState('');
  const [adding, setAdding] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => setTerm(query), 250);
    return () => clearTimeout(timer);
  }, [query]);

  const { data, error, loading, reload } = useApi(() => api.customers(term), [term]);

  const customers = data?.customers ?? [];
  const visible = customers;
  const owed = customers.reduce((sum, customer) => sum + Math.max(0, customer.balanceCents ?? 0), 0);
  const debtorCount = customers.filter((customer) => (customer.balanceCents ?? 0) > 0).length;

  return (
    <div className="page">
      <PageHeader
        title="Customers"
        subtitle={
          owed > 0
            ? `${money(owed)} owed to you across ${debtorCount} customer${debtorCount === 1 ? '' : 's'}.`
            : 'Nobody owes you anything right now.'
        }
        actions={
          <button className="btn btn-primary" type="button" onClick={() => setAdding(true)}>
            <Icon name="plus" size={16} /> Add customer
          </button>
        }
      />

      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="search-box">
        <Icon name="search" size={18} />
        <input
          className="search-input"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Search name or phone"
          aria-label="Search customers"
        />
      </div>

      {loading && !data ? <Spinner /> : null}
      {data && visible.length === 0 ? (
        <Empty>{customers.length === 0 ? 'No customers yet.' : `Nothing matches “${query}”.`}</Empty>
      ) : null}

      <ul className="plain-list card-list">
        {visible.map((customer) => {
          const balance = customer.balanceCents ?? 0;
          const overdue = customer.overdueCents ?? 0;
          return (
            <li key={customer.id}>
              <button type="button" className="plain-row row-button" onClick={() => navigate(`/customers/${customer.id}`)}>
                <span className="list-main">
                  <span className="list-title">{customer.name}</span>
                  <span className="list-sub">{customer.phone || customer.address || 'No contact details'}</span>
                </span>
                <span className="row-end">
                  {balance > 0 ? <strong>{money(balance)}</strong> : <span className="muted small">No balance</span>}
                  {overdue > 0 ? <span className="badge badge-bad">{money(overdue)} overdue</span> : null}
                </span>
              </button>
            </li>
          );
        })}
      </ul>

      {adding ? (
        <CustomerModal
          onClose={() => setAdding(false)}
          onSaved={() => {
            setAdding(false);
            reload();
          }}
        />
      ) : null}
    </div>
  );
}

function CustomerModal({
  onClose,
  onSaved,
}: {
  onClose: () => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [note, setNote] = useState('');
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
      await api.createCustomer({ name, phone, address, note });
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="New customer"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save customer'}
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
