import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { accountLedger, todayISO, uid } from '../store';
import type { Account, Ledger, Txn, TxnSeed, TxnType } from '../types';
import { Icon } from './Icon';

const CATEGORIES: Record<string, string[]> = {
  'expense-business': [
    'Stock purchase',
    'Rent',
    'Utilities',
    'Transport',
    'Salaries',
    'Marketing',
    'Packaging',
    'Other',
  ],
  'income-business': ['Sales', 'Client payment', 'Refund', 'Other income'],
  'expense-personal': [
    'Food',
    'Groceries',
    'Rent',
    'Utilities',
    'Transport',
    'Health',
    'Shopping',
    'Education',
    'Family',
    'Other',
  ],
  'income-personal': ['Salary', 'Freelance', 'Gift', 'Other income'],
};

const TYPES: { value: TxnType; label: string }[] = [
  { value: 'expense', label: 'Expense' },
  { value: 'income', label: 'Income' },
  { value: 'transfer', label: 'Transfer' },
];

const LEDGERS: { value: Ledger; label: string }[] = [
  { value: 'business', label: 'Business' },
  { value: 'personal', label: 'Personal' },
];

interface Props {
  accounts: Account[];
  initial: Txn | null;
  seed: TxnSeed;
  onSave: (txn: Txn) => void;
  onClose: () => void;
}

export function TransactionForm({ accounts, initial, seed, onSave, onClose }: Props) {
  const startingLedger: Ledger = initial
    ? accountLedger(accounts, initial.accountId)
    : seed.ledger ?? 'personal';

  const [type, setType] = useState<TxnType>(initial?.type ?? seed.type ?? 'expense');
  const [ledger, setLedger] = useState<Ledger>(startingLedger);
  const [accountId, setAccountId] = useState(initial?.accountId ?? seed.accountId ?? '');
  const [toAccountId, setToAccountId] = useState(initial?.toAccountId ?? seed.toAccountId ?? '');
  const [amount, setAmount] = useState(initial ? String(initial.amount) : '');
  const [date, setDate] = useState(initial?.date ?? todayISO());
  const [category, setCategory] = useState(
    initial?.category && initial.category !== 'Transfer' ? initial.category : seed.category ?? '',
  );
  const [note, setNote] = useState(initial?.note ?? '');
  const [error, setError] = useState('');

  // Keep the chosen account valid whenever the ledger or type changes.
  useEffect(() => {
    if (type === 'transfer') return;
    const pool = accounts.filter((account) => account.ledger === ledger);
    if (!pool.some((account) => account.id === accountId)) {
      setAccountId(pool[0]?.id ?? '');
    }
  }, [type, ledger, accounts, accountId]);

  useEffect(() => {
    if (type !== 'transfer') return;
    const others = accounts.filter((account) => account.id !== accountId);
    if (!others.some((account) => account.id === toAccountId)) {
      setToAccountId(others[0]?.id ?? '');
    }
  }, [type, accountId, toAccountId, accounts]);

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') onClose();
    }
    window.addEventListener('keydown', onKeyDown);
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      document.body.style.overflow = previous;
    };
  }, [onClose]);

  const pool = type === 'transfer' ? accounts : accounts.filter((account) => account.ledger === ledger);
  const destinations = accounts.filter((account) => account.id !== accountId);
  const suggestions = useMemo(
    () => CATEGORIES[`${type}-${ledger}`] ?? [],
    [type, ledger],
  );

  function submit(event: FormEvent) {
    event.preventDefault();
    const value = Number(amount);
    if (!Number.isFinite(value) || value <= 0) {
      setError('Enter an amount above zero.');
      return;
    }
    if (!accountId) {
      setError(type === 'transfer' ? 'Choose the account to move money from.' : 'Choose an account first.');
      return;
    }
    if (type === 'transfer' && (!toAccountId || toAccountId === accountId)) {
      setError('Choose two different accounts for a transfer.');
      return;
    }

    const next: Txn = {
      id: initial?.id ?? uid(),
      date: date || todayISO(),
      type,
      amount: Math.round(value * 100) / 100,
      accountId,
      toAccountId: type === 'transfer' ? toAccountId : undefined,
      category: type === 'transfer' ? 'Transfer' : category.trim() || 'Uncategorised',
      note: note.trim(),
      createdAt: initial?.createdAt ?? new Date().toISOString(),
    };

    onSave(next);
    onClose();
  }

  return (
    <div
      className="modal-backdrop"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <form className="modal" onSubmit={submit} role="dialog" aria-modal="true" aria-labelledby="entry-title">
        <div className="modal-head">
          <h2 id="entry-title">{initial ? 'Edit entry' : 'New entry'}</h2>
          <button type="button" className="icon-btn always" onClick={onClose} aria-label="Close">
            <Icon name="close" size={17} />
          </button>
        </div>

        <div className="segmented wide" role="tablist" aria-label="Entry type">
          {TYPES.map((option) => (
            <button
              key={option.value}
              type="button"
              role="tab"
              aria-selected={type === option.value}
              className={type === option.value ? 'active' : ''}
              onClick={() => {
                setType(option.value);
                setError('');
              }}
            >
              {option.label}
            </button>
          ))}
        </div>

        {type !== 'transfer' && (
          <div className="segmented wide ledger-toggle" role="tablist" aria-label="Money type">
            {LEDGERS.map((option) => (
              <button
                key={option.value}
                type="button"
                role="tab"
                aria-selected={ledger === option.value}
                className={ledger === option.value ? 'active' : ''}
                onClick={() => {
                  setLedger(option.value);
                  setCategory('');
                }}
              >
                {option.label}
              </button>
            ))}
          </div>
        )}

        <label className="field">
          <span>Amount</span>
          <div className="amount-field">
            <span className="taka">৳</span>
            <input
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              inputMode="decimal"
              placeholder="0"
              autoFocus
              aria-label="Amount in taka"
            />
          </div>
        </label>

        {type === 'transfer' ? (
          <>
            <div className="row-2">
              <label className="field">
                <span>From</span>
                <select value={accountId} onChange={(event) => setAccountId(event.target.value)}>
                  {pool.map((account) => (
                    <option key={account.id} value={account.id}>
                      {account.name} · {account.ledger}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                <span>To</span>
                <select value={toAccountId} onChange={(event) => setToAccountId(event.target.value)}>
                  {destinations.map((account) => (
                    <option key={account.id} value={account.id}>
                      {account.name} · {account.ledger}
                    </option>
                  ))}
                </select>
              </label>
            </div>
            <label className="field">
              <span>Date</span>
              <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
            </label>
          </>
        ) : (
          <>
            <div className="row-2">
              <label className="field">
                <span>{type === 'income' ? 'Into account' : 'From account'}</span>
                <select value={accountId} onChange={(event) => setAccountId(event.target.value)}>
                  {pool.map((account) => (
                    <option key={account.id} value={account.id}>
                      {account.name}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                <span>Date</span>
                <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
              </label>
            </div>

            <label className="field">
              <span>Category</span>
              <input
                value={category}
                onChange={(event) => setCategory(event.target.value)}
                list="entry-categories"
                placeholder={ledger === 'business' ? 'e.g. Stock purchase' : 'e.g. Groceries'}
                maxLength={40}
              />
              <datalist id="entry-categories">
                {suggestions.map((option) => (
                  <option key={option} value={option} />
                ))}
              </datalist>
            </label>
          </>
        )}

        <label className="field">
          <span>
            Note <em>optional</em>
          </span>
          <input
            value={note}
            onChange={(event) => setNote(event.target.value)}
            placeholder={type === 'transfer' ? 'e.g. Owner draw' : 'e.g. Friday stock run'}
            maxLength={120}
          />
        </label>

        {pool.length === 0 && (
          <p className="form-hint">
            No {type === 'transfer' ? '' : `${ledger} `}accounts yet. Add one on the Accounts page first.
          </p>
        )}

        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}

        <div className="form-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary">
            {initial ? 'Save changes' : 'Add entry'}
          </button>
        </div>
      </form>
    </div>
  );
}
