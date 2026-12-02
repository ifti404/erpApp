import { useMemo, useState, type FormEvent } from 'react';
import { balanceMap, ledgerTotal } from '../store';
import { money } from '../format';
import type { Account, AccountKind, Ledger, Txn } from '../types';
import { Icon, type IconName } from '../components/Icon';

const KIND_LABEL: Record<AccountKind, string> = {
  cash: 'Cash',
  bank: 'Bank',
  mobile: 'Mobile wallet',
  card: 'Card',
};

const KIND_ICON: Record<AccountKind, IconName> = {
  cash: 'wallet',
  bank: 'bank',
  mobile: 'phone',
  card: 'card',
};

const KINDS: AccountKind[] = ['cash', 'bank', 'mobile', 'card'];
const LEDGERS: Ledger[] = ['business', 'personal'];

interface Props {
  accounts: Account[];
  txns: Txn[];
  addAccount: (account: Omit<Account, 'id' | 'createdAt'>) => void;
  updateAccount: (account: Account) => void;
  deleteAccount: (id: string) => string | null;
  resetAll: () => void;
}

interface AccountValues {
  name: string;
  kind: AccountKind;
  opening: number;
}

function AccountForm({
  ledger,
  account,
  onSave,
  onCancel,
}: {
  ledger: Ledger;
  account: Account | null;
  onSave: (values: AccountValues) => void;
  onCancel: () => void;
}) {
  const [name, setName] = useState(account?.name ?? '');
  const [kind, setKind] = useState<AccountKind>(account?.kind ?? 'cash');
  const [opening, setOpening] = useState(account ? String(account.opening) : '');
  const [error, setError] = useState('');

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!name.trim()) {
      setError('Give the account a name.');
      return;
    }
    const value = Number(opening || '0');
    if (!Number.isFinite(value)) {
      setError('Opening balance must be a number.');
      return;
    }
    onSave({ name: name.trim(), kind, opening: Math.round(value * 100) / 100 });
  }

  return (
    <form className="account-form" onSubmit={submit}>
      <div className="row-2">
        <label className="field">
          <span>Name</span>
          <input
            value={name}
            onChange={(event) => setName(event.target.value)}
            placeholder={ledger === 'business' ? 'e.g. Business bank' : 'e.g. bKash'}
            autoFocus
            maxLength={40}
          />
        </label>
        <label className="field">
          <span>Type</span>
          <select value={kind} onChange={(event) => setKind(event.target.value as AccountKind)}>
            {KINDS.map((option) => (
              <option key={option} value={option}>
                {KIND_LABEL[option]}
              </option>
            ))}
          </select>
        </label>
      </div>

      <label className="field">
        <span>
          Opening balance <em>optional</em>
        </span>
        <div className="amount-field compact">
          <span className="taka">৳</span>
          <input
            value={opening}
            onChange={(event) => setOpening(event.target.value)}
            inputMode="decimal"
            placeholder="0"
            aria-label="Opening balance in taka"
          />
        </div>
      </label>

      {error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}

      <div className="form-actions">
        <button type="button" className="btn btn-ghost" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="btn btn-primary">
          {account ? 'Save' : 'Add account'}
        </button>
      </div>
    </form>
  );
}

export function Accounts({ accounts, txns, addAccount, updateAccount, deleteAccount, resetAll }: Props) {
  const [adding, setAdding] = useState<Ledger | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [error, setError] = useState('');
  const map = useMemo(() => balanceMap(accounts, txns), [accounts, txns]);

  function remove(account: Account) {
    const used = txns.filter(
      (txn) => txn.accountId === account.id || txn.toAccountId === account.id,
    ).length;
    const question =
      used > 0
        ? `“${account.name}” has ${used} ${used === 1 ? 'entry' : 'entries'} and cannot be deleted yet.`
        : `Delete “${account.name}”?`;
    if (!window.confirm(question)) return;
    if (used > 0) return;
    setError(deleteAccount(account.id) ?? '');
  }

  return (
    <>
      <div className="view-head">
        <div>
          <h1>Accounts</h1>
          <p className="muted">The cash, banks and wallets that hold your money.</p>
        </div>
      </div>

      {error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}

      <div className="account-sections">
        {LEDGERS.map((ledger) => {
          const list = accounts.filter((account) => account.ledger === ledger);
          const total = ledgerTotal(accounts, map, ledger);
          const editingAccount = list.find((account) => account.id === editing) ?? null;

          return (
            <section className="card" key={ledger}>
              <div className="card-head">
                <div className="card-title">
                  <h2>{ledger === 'business' ? 'Business accounts' : 'Personal accounts'}</h2>
                  <span className="muted small">{money(total)} total</span>
                </div>
                <button
                  type="button"
                  className="link"
                  onClick={() => {
                    setEditing(null);
                    setAdding(ledger);
                    setError('');
                  }}
                >
                  <Icon name="plus" size={14} /> Add account
                </button>
              </div>

              {adding === ledger && (
                <AccountForm
                  ledger={ledger}
                  account={null}
                  onCancel={() => setAdding(null)}
                  onSave={(values) => {
                    addAccount({ ...values, ledger });
                    setAdding(null);
                  }}
                />
              )}

              {editingAccount && (
                <AccountForm
                  ledger={editingAccount.ledger}
                  account={editingAccount}
                  onCancel={() => setEditing(null)}
                  onSave={(values) => {
                    updateAccount({ ...editingAccount, ...values });
                    setEditing(null);
                  }}
                />
              )}

              {list.length > 0 ? (
                <div className="account-rows">
                  {list.map((account) => (
                    <div className="account-row" key={account.id}>
                      <span className="account-kind-icon">
                        <Icon name={KIND_ICON[account.kind]} size={16} />
                      </span>
                      <div className="account-main">
                        <span className="account-name">{account.name}</span>
                        <span className="account-kind">{KIND_LABEL[account.kind]}</span>
                      </div>
                      <span className="account-bal">{money(map[account.id] ?? 0)}</span>
                      <div className="row-actions">
                        <button
                          type="button"
                          className="icon-btn always"
                          onClick={() => {
                            setAdding(null);
                            setEditing(account.id);
                          }}
                          aria-label={`Edit ${account.name}`}
                        >
                          <Icon name="edit" size={16} />
                        </button>
                        <button
                          type="button"
                          className="icon-btn always danger"
                          onClick={() => remove(account)}
                          aria-label={`Delete ${account.name}`}
                        >
                          <Icon name="trash" size={16} />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="muted small pad-top">No accounts here yet.</p>
              )}
            </section>
          );
        })}
      </div>

      <section className="card data-card">
        <div>
          <h2>Your data</h2>
          <p className="muted small">
            Everything is saved in this browser on this device. Clearing browser data will erase it.
          </p>
        </div>
        <button
          type="button"
          className="btn btn-ghost danger-text"
          onClick={() => {
            if (
              window.confirm(
                'Erase every account and entry, and start over with the default accounts?',
              )
            ) {
              resetAll();
              setAdding(null);
              setEditing(null);
              setError('');
            }
          }}
        >
          Erase everything
        </button>
      </section>
    </>
  );
}
