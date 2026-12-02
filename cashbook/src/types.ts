export type Ledger = 'business' | 'personal';
export type AccountKind = 'cash' | 'bank' | 'mobile' | 'card';
export type TxnType = 'income' | 'expense' | 'transfer';

export type View = 'overview' | 'transactions' | 'business' | 'accounts';

export interface Account {
  id: string;
  name: string;
  kind: AccountKind;
  ledger: Ledger;
  opening: number;
  createdAt: string;
}

export interface Txn {
  id: string;
  /** Local calendar date, YYYY-MM-DD. */
  date: string;
  type: TxnType;
  amount: number;
  accountId: string;
  toAccountId?: string;
  category: string;
  note: string;
  createdAt: string;
}

export interface TxnSeed {
  type?: TxnType;
  ledger?: Ledger;
  accountId?: string;
  toAccountId?: string;
  category?: string;
}

export const LEDGER_LABEL: Record<Ledger, string> = {
  business: 'Business',
  personal: 'Personal',
};
