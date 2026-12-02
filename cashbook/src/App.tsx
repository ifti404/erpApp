import { useState } from 'react';
import { useCashbook } from './store';
import type { Txn, TxnSeed, View } from './types';
import { Icon } from './components/Icon';
import { TransactionForm } from './components/TransactionForm';
import { Overview } from './pages/Overview';
import { Transactions } from './pages/Transactions';
import { Business } from './pages/Business';
import { Accounts } from './pages/Accounts';

const NAV: { id: View; label: string }[] = [
  { id: 'overview', label: 'Overview' },
  { id: 'transactions', label: 'Transactions' },
  { id: 'business', label: 'Business' },
  { id: 'accounts', label: 'Accounts' },
];

export default function App() {
  const book = useCashbook();
  const { accounts, txns } = book.state;
  const [view, setView] = useState<View>('overview');
  const [entry, setEntry] = useState<{ txn: Txn | null; seed: TxnSeed } | null>(null);

  function openNew(seed: TxnSeed = {}) {
    setEntry({ txn: null, seed });
  }

  function openEdit(txn: Txn) {
    setEntry({ txn, seed: {} });
  }

  function handleDelete(txn: Txn) {
    if (window.confirm('Delete this entry? This cannot be undone.')) {
      book.deleteTxn(txn.id);
    }
  }

  return (
    <div className="app">
      <header className="app-header">
        <div className="header-inner">
          <button type="button" className="brand" onClick={() => setView('overview')}>
            <span className="brand-mark">৳</span>
            <span>Cashbook</span>
          </button>

          <nav className="nav" aria-label="Sections">
            {NAV.map((item) => (
              <button
                key={item.id}
                type="button"
                className={view === item.id ? 'nav-btn active' : 'nav-btn'}
                aria-current={view === item.id ? 'page' : undefined}
                onClick={() => setView(item.id)}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <div className="header-actions">
            <button type="button" className="btn btn-primary" onClick={() => openNew()}>
              <Icon name="plus" size={17} />
              <span>Add entry</span>
            </button>
          </div>
        </div>
      </header>

      <main className="page">
        {view === 'overview' && (
          <Overview
            accounts={accounts}
            txns={txns}
            onNew={openNew}
            onEdit={openEdit}
            onDelete={handleDelete}
            onNavigate={setView}
          />
        )}
        {view === 'transactions' && (
          <Transactions
            accounts={accounts}
            txns={txns}
            onNew={() => openNew()}
            onEdit={openEdit}
            onDelete={handleDelete}
          />
        )}
        {view === 'business' && (
          <Business
            accounts={accounts}
            txns={txns}
            onNew={openNew}
            onEdit={openEdit}
            onDelete={handleDelete}
          />
        )}
        {view === 'accounts' && (
          <Accounts
            accounts={accounts}
            txns={txns}
            addAccount={book.addAccount}
            updateAccount={book.updateAccount}
            deleteAccount={book.deleteAccount}
            resetAll={book.resetAll}
          />
        )}
      </main>

      <button type="button" className="fab" onClick={() => openNew()} aria-label="Add entry">
        <Icon name="plus" size={24} />
      </button>

      {entry && (
        <TransactionForm
          accounts={accounts}
          initial={entry.txn}
          seed={entry.seed}
          onSave={book.saveTxn}
          onClose={() => setEntry(null)}
        />
      )}
    </div>
  );
}
