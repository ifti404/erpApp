import type { Account, Txn } from '../types';
import { money } from '../format';
import { Icon, type IconName } from './Icon';

const ICON: Record<Txn['type'], IconName> = {
  income: 'arrow-down-left',
  expense: 'arrow-up-right',
  transfer: 'swap',
};

interface Props {
  txn: Txn;
  accounts: Account[];
  onEdit: (txn: Txn) => void;
  onDelete: (txn: Txn) => void;
}

export function TxnRow({ txn, accounts, onEdit, onDelete }: Props) {
  const from = accounts.find((account) => account.id === txn.accountId);
  const to = txn.toAccountId
    ? accounts.find((account) => account.id === txn.toAccountId)
    : undefined;
  const ledger = from?.ledger ?? 'personal';
  const isTransfer = txn.type === 'transfer';

  const title = isTransfer ? `To ${to?.name ?? 'account'}` : txn.category || 'Uncategorised';
  const meta = isTransfer
    ? `From ${from?.name ?? 'account'}${txn.note ? ` · ${txn.note}` : ''}`
    : [from?.name, txn.note].filter(Boolean).join(' · ');

  const amountText = isTransfer
    ? money(txn.amount)
    : `${txn.type === 'income' ? '+' : '−'}${money(txn.amount)}`;

  return (
    <div className="txn">
      <button
        type="button"
        className="txn-main"
        onClick={() => onEdit(txn)}
        aria-label={`Edit ${title}`}
      >
        <span className={`txn-icon ${txn.type}`}>
          <Icon name={ICON[txn.type]} size={17} />
        </span>
        <span className="txn-text">
          <span className="txn-title">{title}</span>
          <span className="txn-meta">{meta || '—'}</span>
        </span>
        <span className="txn-side">
          <span className={`txn-amount ${txn.type}`}>{amountText}</span>
          <span className={`chip ${isTransfer ? 'neutral' : ledger}`}>
            {isTransfer ? 'transfer' : ledger}
          </span>
        </span>
      </button>
      <button
        type="button"
        className="icon-btn danger"
        onClick={() => onDelete(txn)}
        aria-label="Delete entry"
      >
        <Icon name="trash" size={16} />
      </button>
    </div>
  );
}
