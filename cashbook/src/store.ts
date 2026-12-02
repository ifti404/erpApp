import { useCallback, useEffect, useState } from 'react';
import type { Account, AccountKind, Ledger, Txn } from './types';

const STORAGE_KEY = 'cashbook.v1';

export interface CashbookState {
  accounts: Account[];
  txns: Txn[];
}

export interface CashbookApi {
  state: CashbookState;
  saveTxn: (txn: Txn) => void;
  deleteTxn: (id: string) => void;
  addAccount: (account: Omit<Account, 'id' | 'createdAt'>) => void;
  updateAccount: (account: Account) => void;
  deleteAccount: (id: string) => string | null;
  resetAll: () => void;
}

export function uid(): string {
  try {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID();
    }
  } catch {
    // ignore and fall through to the manual id
  }
  return `id-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

export function todayISO(date = new Date()): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function monthKey(iso: string): string {
  return iso.slice(0, 7);
}

function starterState(): CashbookState {
  const now = new Date().toISOString();
  const make = (name: string, kind: AccountKind, ledger: Ledger): Account => ({
    id: uid(),
    name,
    kind,
    ledger,
    opening: 0,
    createdAt: now,
  });

  return {
    accounts: [
      make('Business cash', 'cash', 'business'),
      make('Cash', 'cash', 'personal'),
      make('bKash', 'mobile', 'personal'),
    ],
    txns: [],
  };
}

function readState(): CashbookState {
  if (typeof window === 'undefined') return starterState();
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return starterState();
    const parsed = JSON.parse(raw) as Partial<CashbookState>;
    if (!Array.isArray(parsed.accounts) || !Array.isArray(parsed.txns)) {
      return starterState();
    }
    return { accounts: parsed.accounts, txns: parsed.txns };
  } catch {
    return starterState();
  }
}

export function useCashbook(): CashbookApi {
  const [state, setState] = useState<CashbookState>(readState);

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch {
      // Storage can be unavailable or full; the app keeps working in memory.
    }
  }, [state]);

  const saveTxn = useCallback((txn: Txn) => {
    setState((prev) => ({
      ...prev,
      txns: prev.txns.some((item) => item.id === txn.id)
        ? prev.txns.map((item) => (item.id === txn.id ? txn : item))
        : [txn, ...prev.txns],
    }));
  }, []);

  const deleteTxn = useCallback((id: string) => {
    setState((prev) => ({ ...prev, txns: prev.txns.filter((txn) => txn.id !== id) }));
  }, []);

  const addAccount = useCallback((values: Omit<Account, 'id' | 'createdAt'>) => {
    const account: Account = { ...values, id: uid(), createdAt: new Date().toISOString() };
    setState((prev) => ({ ...prev, accounts: [...prev.accounts, account] }));
  }, []);

  const updateAccount = useCallback((account: Account) => {
    setState((prev) => ({
      ...prev,
      accounts: prev.accounts.map((item) => (item.id === account.id ? account : item)),
    }));
  }, []);

  const deleteAccount = useCallback(
    (id: string): string | null => {
      const used = state.txns.filter((txn) => txn.accountId === id || txn.toAccountId === id).length;
      if (used > 0) {
        return `This account has ${used} ${used === 1 ? 'entry' : 'entries'} attached. Delete or move ${
          used === 1 ? 'it' : 'them'
        } first.`;
      }
      if (state.accounts.length <= 1) return 'Keep at least one account.';
      setState((prev) => ({ ...prev, accounts: prev.accounts.filter((account) => account.id !== id) }));
      return null;
    },
    [state],
  );

  const resetAll = useCallback(() => setState(starterState()), []);

  return { state, saveTxn, deleteTxn, addAccount, updateAccount, deleteAccount, resetAll };
}

/** Running balance for every account, opening balances included. */
export function balanceMap(accounts: Account[], txns: Txn[]): Record<string, number> {
  const map: Record<string, number> = {};
  for (const account of accounts) map[account.id] = account.opening;

  for (const txn of txns) {
    if (map[txn.accountId] === undefined) continue;
    if (txn.type === 'income') map[txn.accountId] += txn.amount;
    if (txn.type === 'expense') map[txn.accountId] -= txn.amount;
    if (txn.type === 'transfer') {
      map[txn.accountId] -= txn.amount;
      if (txn.toAccountId && map[txn.toAccountId] !== undefined) {
        map[txn.toAccountId] += txn.amount;
      }
    }
  }

  return map;
}

export function accountLedger(accounts: Account[], id: string | undefined): Ledger {
  return accounts.find((account) => account.id === id)?.ledger ?? 'personal';
}

export function ledgerTotal(
  accounts: Account[],
  map: Record<string, number>,
  ledger: Ledger,
): number {
  return accounts
    .filter((account) => account.ledger === ledger)
    .reduce((sum, account) => sum + (map[account.id] ?? 0), 0);
}

/** Newest date first, then newest entry first. */
export function sortTxns(txns: Txn[]): Txn[] {
  return [...txns].sort((a, b) =>
    a.date === b.date ? b.createdAt.localeCompare(a.createdAt) : b.date.localeCompare(a.date),
  );
}

export function monthTotals(txns: Txn[], month: string): { inflow: number; outflow: number; net: number } {
  let inflow = 0;
  let outflow = 0;
  for (const txn of txns) {
    if (!txn.date.startsWith(month)) continue;
    if (txn.type === 'income') inflow += txn.amount;
    if (txn.type === 'expense') outflow += txn.amount;
  }
  return { inflow, outflow, net: inflow - outflow };
}
