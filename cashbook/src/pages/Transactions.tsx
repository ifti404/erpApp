import { useMemo, useState } from 'react';
import { accountLedger, monthKey, sortTxns, todayISO } from '../store';
import { dateLabel, monthLabel } from '../format';
import type { Account, Ledger, Txn } from '../types';
import { TxnRow } from '../components/TxnRow';
import { Icon } from '../components/Icon';

interface Props {
  accounts: Account[];
  txns: Txn[];
  onNew: () => void;
  onEdit: (txn: Txn) => void;
  onDelete: (txn: Txn) => void;
}

export function Transactions({ accounts, txns, onNew, onEdit, onDelete }: Props) {
  const current = monthKey(todayISO());
  const [ledger, setLedger] = useState<'all' | Ledger>('all');
  const [month, setMonth] = useState<string>(current);
  const [query, setQuery] = useState('');

  const months = useMemo(() => {
    const all = new Set(txns.map((txn) => monthKey(txn.date)));
    all.add(current);
    return [...all].sort().reverse();
  }, [txns, current]);

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return sortTxns(
      txns.filter((txn) => {
        if (ledger !== 'all' && accountLedger(accounts, txn.accountId) !== ledger) return false;
        if (month !== 'all' && monthKey(txn.date) !== month) return false;
        if (!needle) return true;
        const from = accounts.find((account) => account.id === txn.accountId)?.name ?? '';
        const to = txn.toAccountId
          ? accounts.find((account) => account.id === txn.toAccountId)?.name ?? ''
          : '';
        return [txn.category, txn.note, from, to, String(txn.amount)]
          .join(' ')
          .toLowerCase()
          .includes(needle);
      }),
    );
  }, [txns, accounts, ledger, month, query]);

  const groups = useMemo(() => {
    const byDate = new Map<string, Txn[]>();
    for (const txn of filtered) {
      const rows = byDate.get(txn.date);
      if (rows) rows.push(txn);
      else byDate.set(txn.date, [txn]);
    }
    return [...byDate.entries()];
  }, [filtered]);

  return (
    <>
      <div className="view-head">
        <div>
          <h1>Transactions</h1>
          <p className="muted">Every entry, business and personal, in one list.</p>
        </div>
      </div>

      <div className="filters">
        <div className="segmented">
          {(
            [
              ['all', 'All'],
              ['business', 'Business'],
              ['personal', 'Personal'],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              className={ledger === value ? 'active' : ''}
              onClick={() => setLedger(value)}
            >
              {label}
            </button>
          ))}
        </div>

        <select
          className="control"
          value={month}
          onChange={(event) => setMonth(event.target.value)}
          aria-label="Month"
        >
          {months.map((key) => (
            <option key={key} value={key}>
              {monthLabel(key)}
            </option>
          ))}
          <option value="all">All time</option>
        </select>

        <label className="search">
          <Icon name="search" size={16} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Search notes, categories, amounts"
            aria-label="Search transactions"
          />
        </label>
      </div>

      {groups.length > 0 ? (
        <div className="groups">
          {groups.map(([date, rows]) => (
            <section className="day" key={date}>
              <div className="day-head">
                <span>{dateLabel(date)}</span>
                <span>
                  {rows.length} {rows.length === 1 ? 'entry' : 'entries'}
                </span>
              </div>
              <div className="txn-list">
                {rows.map((txn) => (
                  <TxnRow
                    key={txn.id}
                    txn={txn}
                    accounts={accounts}
                    onEdit={onEdit}
                    onDelete={onDelete}
                  />
                ))}
              </div>
            </section>
          ))}
        </div>
      ) : (
        <div className="empty">
          <strong>{txns.length > 0 ? 'Nothing matches these filters' : 'No entries yet'}</strong>
          {txns.length > 0
            ? 'Try another month or clear the search.'
            : 'Your entries will appear here as you add them.'}
          <div className="empty-actions">
            {txns.length > 0 ? (
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => {
                  setMonth('all');
                  setLedger('all');
                  setQuery('');
                }}
              >
                Clear filters
              </button>
            ) : (
              <button type="button" className="btn btn-primary" onClick={onNew}>
                <Icon name="plus" size={16} /> Add entry
              </button>
            )}
          </div>
        </div>
      )}

      {filtered.length > 0 && (
        <p className="list-foot muted small">
          {filtered.length} {filtered.length === 1 ? 'entry' : 'entries'} shown
        </p>
      )}
    </>
  );
}
