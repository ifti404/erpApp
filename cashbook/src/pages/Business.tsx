import { useMemo } from 'react';
import { accountLedger, balanceMap, ledgerTotal, monthKey, sortTxns, todayISO } from '../store';
import { money } from '../format';
import type { Account, Txn, TxnSeed } from '../types';
import { TxnRow } from '../components/TxnRow';

interface Props {
  accounts: Account[];
  txns: Txn[];
  onNew: (seed?: TxnSeed) => void;
  onEdit: (txn: Txn) => void;
  onDelete: (txn: Txn) => void;
}

export function Business({ accounts, txns, onNew, onEdit, onDelete }: Props) {
  const map = useMemo(() => balanceMap(accounts, txns), [accounts, txns]);
  const businessAccounts = accounts.filter((account) => account.ledger === 'business');
  const personalAccounts = accounts.filter((account) => account.ledger === 'personal');
  const balance = ledgerTotal(accounts, map, 'business');

  const businessTxns = useMemo(
    () => sortTxns(txns.filter((txn) => accountLedger(accounts, txn.accountId) === 'business')),
    [txns, accounts],
  );

  const month = monthKey(todayISO());
  const { inflow, outflow } = useMemo(() => {
    let moneyIn = 0;
    let moneyOut = 0;
    for (const txn of txns) {
      if (!txn.date.startsWith(month)) continue;
      const fromLedger = accountLedger(accounts, txn.accountId);
      const toLedger = txn.toAccountId ? accountLedger(accounts, txn.toAccountId) : null;

      if (txn.type === 'income' && fromLedger === 'business') moneyIn += txn.amount;
      if (txn.type === 'expense' && fromLedger === 'business') moneyOut += txn.amount;
      if (txn.type === 'transfer') {
        if (fromLedger === 'business' && toLedger !== 'business') moneyOut += txn.amount;
        if (toLedger === 'business' && fromLedger !== 'business') moneyIn += txn.amount;
      }
    }
    return { inflow: moneyIn, outflow: moneyOut };
  }, [txns, accounts, month]);

  const firstBusiness = businessAccounts[0]?.id;
  const firstPersonal = personalAccounts[0]?.id;

  return (
    <>
      <div className="view-head">
        <div>
          <h1>Business</h1>
          <p className="muted">The money your business holds, and where it goes.</p>
        </div>
      </div>

      <section className="card business-hero">
        <span className="stat-label">
          <span className="dot light" /> Business money
        </span>
        <div className="hero-value">{money(balance)}</div>
        <p className="hero-note">
          {businessAccounts.length > 0
            ? `Available across ${businessAccounts.length} ${
                businessAccounts.length === 1 ? 'account' : 'accounts'
              }`
            : 'No business accounts yet'}
        </p>

        <div className="hero-split">
          <div>
            <span className="label">In this month</span>
            <strong>{money(inflow)}</strong>
          </div>
          <div>
            <span className="label">Out this month</span>
            <strong>{money(outflow)}</strong>
          </div>
        </div>

        <div className="hero-actions">
          <button
            type="button"
            className="btn btn-white"
            onClick={() => onNew({ type: 'expense', ledger: 'business', accountId: firstBusiness })}
          >
            Spend from business
          </button>
          <button
            type="button"
            className="btn btn-light"
            onClick={() => onNew({ type: 'income', ledger: 'business', accountId: firstBusiness })}
          >
            Add income
          </button>
          <button
            type="button"
            className="btn btn-light"
            onClick={() =>
              onNew({
                type: 'transfer',
                ledger: 'business',
                accountId: firstBusiness,
                toAccountId: firstPersonal,
              })
            }
          >
            Move to personal
          </button>
        </div>
      </section>

      <div className="split">
        <section className="card">
          <div className="card-head">
            <h2>Business activity</h2>
            <span className="muted small">
              {businessTxns.length} {businessTxns.length === 1 ? 'entry' : 'entries'}
            </span>
          </div>
          {businessTxns.length > 0 ? (
            <div className="txn-list">
              {businessTxns.slice(0, 10).map((txn) => (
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
              <strong>Nothing logged yet</strong>
              Use the buttons above to record business money in or out.
            </div>
          )}
        </section>

        <section className="card">
          <div className="card-head">
            <h2>Business accounts</h2>
            <span className="muted small">{money(balance)}</span>
          </div>
          {businessAccounts.length > 0 ? (
            <ul className="account-list">
              {businessAccounts.map((account) => (
                <li className="account-item" key={account.id}>
                  <span className="dot" />
                  <div className="account-main">
                    <span className="account-name">{account.name}</span>
                    <span className="account-kind">{account.kind}</span>
                  </div>
                  <span className="account-bal">{money(map[account.id] ?? 0)}</span>
                </li>
              ))}
            </ul>
          ) : (
            <div className="empty">
              <strong>No business accounts</strong>
              Add one on the Accounts page to start tracking business money.
            </div>
          )}
        </section>
      </div>
    </>
  );
}
