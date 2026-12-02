import { useState } from 'react';
import { api } from '../api';
import { formatDateTime, money, parseAmount } from '../format';
import { useApi } from '../hooks';
import { Empty, Field, Icon, Modal, PageHeader, Spinner, Stat } from '../ui';

const CATEGORIES = ['Rent', 'Utilities', 'Salary', 'Transport', 'Packaging', 'Marketing', 'Supplies', 'Repairs', 'Other'];

export default function ExpensesPage() {
  const { data, error, loading, reload } = useApi(() => api.expenses(150), []);
  const [adding, setAdding] = useState(false);

  const expenses = data?.expenses ?? [];
  // Lifetime totals come from the server: the list is capped at 150 rows.
  const totalCents = data?.totals.totalCents ?? 0;
  const totalCount = data?.totals.count ?? 0;
  const currentMonth = monthKey(new Date().toISOString());
  const monthExpenses = expenses.filter((expense) => monthKey(expense.createdAt) === currentMonth);
  const monthCents = monthExpenses.reduce((sum, expense) => sum + expense.amountCents, 0);

  return (
    <div className="page">
      <PageHeader
        title="Expenses"
        subtitle="Money that leaves the shop, grouped by category."
        actions={
          <button className="btn btn-primary" type="button" onClick={() => setAdding(true)}>
            <Icon name="plus" size={16} /> Create expense
          </button>
        }
      />

      {error ? <div className="banner banner-error">{error}</div> : null}

      <div className="stat-grid">
        <Stat
          label="This month"
          value={money(monthCents)}
          sub={`${monthExpenses.length} entr${monthExpenses.length === 1 ? 'y' : 'ies'}`}
          tone={monthCents > 0 ? 'warn' : undefined}
        />
        <Stat label="Total recorded" value={money(totalCents)} sub={`${totalCount} entr${totalCount === 1 ? 'y' : 'ies'}`} />
      </div>

      {loading && !data ? <Spinner /> : null}

      <section className="card">
        <div className="card-head">
          <h2>Expense records</h2>
          <span className="muted small">{expenses.length} shown</span>
        </div>

        {data && expenses.length === 0 ? <Empty>No expenses recorded yet. Use Create expense to add one.</Empty> : null}

        <ul className="plain-list">
          {expenses.map((expense) => (
            <li key={expense.id} className="plain-row">
              <span className="list-main">
                <span className="list-title">{expense.category}</span>
                <span className="list-sub">
                  {formatDateTime(expense.createdAt)}
                  {expense.note ? ` · ${expense.note}` : ''}
                </span>
              </span>
              <strong>{money(expense.amountCents)}</strong>
            </li>
          ))}
        </ul>
      </section>

      {adding ? (
        <ExpenseModal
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

const monthFormatter = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Dhaka',
  year: 'numeric',
  month: '2-digit',
});

function monthKey(iso: string): string {
  return monthFormatter.format(new Date(iso));
}

function ExpenseModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [category, setCategory] = useState(CATEGORIES[0]);
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save() {
    setError('');
    if (!category.trim()) {
      setError('Choose an expense category.');
      return;
    }
    const cents = parseAmount(amount);
    if (!cents || cents <= 0) {
      setError('Enter an amount greater than zero.');
      return;
    }
    setBusy(true);
    try {
      await api.createExpense({ category, amountCents: cents, note });
      onSaved();
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      title="New expense"
      onClose={onClose}
      footer={
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save expense'}
          </button>
        </div>
      }
    >
      <Field label="Category" hint="Pick one or type your own.">
        <input
          className="input"
          list="expense-categories"
          value={category}
          onChange={(event) => setCategory(event.target.value)}
          autoFocus
        />
        <datalist id="expense-categories">
          {CATEGORIES.map((option) => (
            <option key={option} value={option} />
          ))}
        </datalist>
      </Field>
      <Field label="Amount (৳)">
        <input className="input" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
      </Field>
      <Field label="Note" hint="Optional.">
        <input className="input" value={note} onChange={(event) => setNote(event.target.value)} />
      </Field>
      {error ? <p className="form-error">{error}</p> : null}
    </Modal>
  );
}
