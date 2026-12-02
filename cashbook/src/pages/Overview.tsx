import { useMemo } from 'react';
import { balanceMap, ledgerTotal, monthKey, monthTotals, sortTxns, todayISO } from '../store';
import { longDate, money, monthLabel } from '../format';
import type { Account, Txn, TxnSeed, View } from '../types';
import { TxnRow } from '../components/TxnRow';
import { Icon } from '../components/Icon';

interface Props {
  accounts: Account[];
  txns: Txn[];
  onNew: (seed?: TxnSeed) => void;
  onEdit: (txn: Txn) => void;
  onDelete: (txn: Txn) => void;
  onNavigate: (view: View) => void;
}

export function Overview({ accounts, txns, onNew, onEdit, onDelete, onNavigate }: Props) {
  const map = useMemo(() => balanceMap(accounts, txns), [accounts, txns]);
  const business = ledgerTotal(accounts, map, 'business');
  const personal = ledgerTotal(accounts, map, 'personal');
  const total = business + personal;
  const month = monthKey(todayISO());
  const totals = monthTotals(txns, month);
  const recent = sortTxns(txns).slice(0, 6);

  return (
    <>
      <div className="view-head">
        <div>
          <h1>Overview</h1>
          <p className="muted">{longDate()}</p>
        </div>
      </div>

      <section className="stats">
        <div className="card stat">
          <span className="stat-label">All money</span>
          <strong className="stat-value">{money(total)}</strong>
          <span className="stat-note">
            {accounts.length} {accounts.length === 1 ? 'account' : 'accounts'} across both ledgers
          </span>
        </div>

        <div className="card stat stat-business">
          <span className="stat-label">
            <span className="dot" /> Business money
          </span>
          <strong className="stat-value">{money(business)}</strong>
          <button type="button" className="link" onClick={() => onNavigate('business')}>
            Open business money
          </button>
        </div>

        <div className="card stat stat-personal">
          <span className="stat-label">
            <span className="dot personal" /> Personal money
          </span>
          <strong className="stat-value">{money(personal)}</strong>
          <button type="button" className="link" onClick={() => onNavigate('accounts')}>
            See accounts
          </button>
        </div>
      </section>

      <section className="card month-card">
        <div className="card-head">
          <h2>This month</h2>
          <span className="muted small">{monthLabel(month)}</span>
        </div>
        <div className="month-grid">
          <div>
            <span className="label">Money in</span>
            <strong className="pos">{money(totals.inflow)}</strong>
          </div>
          <div>
            <span className="label">Money out</span>
            <strong>{money(totals.outflow)}</strong>
          </div>
          <div>
            <span className="label">Net</span>
            <strong className={totals.net > 0 ? 'pos' : totals.net < 0 ? 'neg' : ''}>
              {money(totals.net)}
            </strong>
          </div>
        </div>
      </section>

      <div className="split">
        <section className="card">
          <div className="card-head">
            <h2>Recent activity</h2>
            {recent.length > 0 && (
              <button type="button" className="link" onClick={() => onNavigate('transactions')}>
                See all
              </button>
            )}
          </div>
          {recent.length > 0 ? (
            <div className="txn-list">
              {recent.map((txn) => (
                <TxnRow
                  key={txn.id}
                  txn={txn}
                  accounts={accounts}
                  onEdit={onEdit}
                  onDelete={onDelete}
                />
              ))}
            </div>
          ) : (
            <div className="empty">
              <strong>No entries yet</strong>
              Log your first income or expense to see where things stand.
              <div className="empty-actions">
                <button type="button" className="btn btn-primary" onClick={() => onNew()}>
                  <Icon name="plus" size={16} /> Add entry
                </button>
              </div>
            </div>
          )}
        </section>

        <section className="card">
          <div className="card-head">
            <h2>Where money sits</h2>
            <button type="button" className="link" onClick={() => onNavigate('accounts')}>
              Manage
            </button>
          </div>
          {accounts.length > 0 ? (
            <ul className="account-list">
              {accounts.map((account) => (
                <li className="account-item" key={account.id}>
                  <span className={`dot ${account.ledger === 'personal' ? 'personal' : ''}`} />
                  <div className="account-main">
                    <span className="account-name">{account.name}</span>
                    <span className="account-kind">{account.ledger}</span>
                  </div>
                  <span className="account-bal">{money(map[account.id] ?? 0)}</span>
                </li>
              ))}
            </ul>
          ) : (
            <div className="empty">
              <strong>No accounts</strong>
              Add a cash or bank account to start tracking.
            </div>
          )}
        </section>
      </div>
    </>
  );
}
