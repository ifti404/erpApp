import { useRef, useState } from 'react';
import { api, type BackupFile } from '../api';
import { formatDateTime } from '../format';
import { Field, PageHeader } from '../ui';

const CSV_TABLES: { key: string; label: string }[] = [
  { key: 'products', label: 'Products' },
  { key: 'sales', label: 'Sales' },
  { key: 'sale_items', label: 'Sale items' },
  { key: 'customers', label: 'Customers' },
  { key: 'payments', label: 'Customer payments' },
  { key: 'purchases', label: 'Purchases' },
  { key: 'supplier_payments', label: 'Supplier payments' },
  { key: 'expenses', label: 'Expenses' },
];

function download(name: string, content: string, type: string): void {
  const url = URL.createObjectURL(new Blob([content], { type }));
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

function toCsv(rows: Record<string, unknown>[]): string {
  const columns = [...new Set(rows.flatMap((row) => Object.keys(row)))];
  const cell = (value: unknown) => {
    const text = value === null || value === undefined ? '' : String(value);
    return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
  };
  return [columns.join(','), ...rows.map((row) => columns.map((column) => cell(row[column])).join(','))].join('\n');
}

const today = () => new Date().toISOString().slice(0, 10);

export default function BackupPage() {
  const [busy, setBusy] = useState('');
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [file, setFile] = useState<BackupFile | null>(null);
  const [fileError, setFileError] = useState('');
  const [confirmed, setConfirmed] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  const rowCount = file
    ? Object.values(file.data).reduce((sum, rows) => sum + (Array.isArray(rows) ? rows.length : 0), 0)
    : 0;

  async function exportBackup() {
    setBusy('json');
    setError('');
    setMessage('');
    try {
      const backup = await api.backup();
      download(`shopdesk-backup-${today()}.json`, JSON.stringify(backup, null, 2), 'application/json');
      setMessage('Backup downloaded — keep the file somewhere other than this computer.');
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy('');
    }
  }

  async function exportCsv(key: string, label: string) {
    setBusy(key);
    setError('');
    setMessage('');
    try {
      const backup = await api.backup();
      const rows = backup.data[key] ?? [];
      if (rows.length === 0) {
        setError(`No ${label.toLowerCase()} to export yet.`);
        return;
      }
      download(`${key}-${today()}.csv`, toCsv(rows), 'text/csv');
      setMessage(`${label} downloaded as CSV.`);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy('');
    }
  }

  async function pickFile(picked: File | undefined) {
    setFileError('');
    setFile(null);
    setConfirmed(false);
    setMessage('');
    setError('');
    if (!picked) return;
    try {
      const parsed = JSON.parse(await picked.text()) as BackupFile;
      if (!parsed || typeof parsed !== 'object' || !parsed.data || typeof parsed.data !== 'object') {
        setFileError('That file is not a ShopDesk backup.');
        return;
      }
      setFile(parsed);
    } catch {
      setFileError('That file could not be read as JSON.');
    }
  }

  async function restore() {
    if (!file) return;
    setBusy('restore');
    setError('');
    setMessage('');
    try {
      const result = await api.restoreBackup(file);
      setMessage(`Restored ${result.rows} row${result.rows === 1 ? '' : 's'}. Reload the page to see the data.`);
      setFile(null);
      setConfirmed(false);
      if (inputRef.current) inputRef.current.value = '';
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy('');
    }
  }

  return (
    <div className="page">
      <PageHeader
        title="Import & export"
        subtitle="Your whole shop in one file, and a way back if something goes wrong."
      />

      {message ? <div className="toast">{message}</div> : null}
      {error ? <div className="banner banner-error">{error}</div> : null}

      <section className="card">
        <div className="card-head">
          <h2>Export</h2>
          <span className="muted small">Everything, for safekeeping</span>
        </div>
        <p className="muted small">
          The JSON file holds products, orders, customers, payments, purchases, expenses and payouts. The CSV files open in
          a spreadsheet.
        </p>
        <div className="page-actions card-action">
          <button type="button" className="btn btn-primary" onClick={exportBackup} disabled={Boolean(busy)}>
            {busy === 'json' ? 'Preparing…' : 'Download backup (.json)'}
          </button>
        </div>
        <div className="page-actions csv-actions">
          {CSV_TABLES.map((entry) => (
            <button
              key={entry.key}
              type="button"
              className="btn btn-ghost"
              onClick={() => exportCsv(entry.key, entry.label)}
              disabled={Boolean(busy)}
            >
              {entry.label} CSV
            </button>
          ))}
        </div>
      </section>

      <section className="card">
        <div className="card-head">
          <h2>Import</h2>
          <span className="muted small">Only into an empty shop</span>
        </div>
        <p className="muted small">
          Restoring replaces everything with the contents of the file. It only works while the shop has no sales,
          purchases, expenses or payments recorded, so an existing ledger cannot be overwritten by accident.
        </p>
        <Field label="Backup file">
          <input
            ref={inputRef}
            className="input"
            type="file"
            accept="application/json,.json"
            onChange={(event) => pickFile(event.target.files?.[0])}
          />
        </Field>
        {fileError ? <p className="form-error">{fileError}</p> : null}
        {file ? (
          <>
            <div className="summary-lines">
              <div className="summary-row">
                <span>Backup from</span>
                <span>{formatDateTime(file.createdAt)}</span>
              </div>
              <div className="summary-row">
                <span>Shop</span>
                <span>{file.shop?.name || '—'}</span>
              </div>
              <div className="summary-row">
                <span>Rows in file</span>
                <strong>{rowCount}</strong>
              </div>
            </div>
            <label className="checkbox-row">
              <input type="checkbox" checked={confirmed} onChange={(event) => setConfirmed(event.target.checked)} />
              <span>Replace the current shop data with this file</span>
            </label>
            <button
              type="button"
              className="btn btn-primary"
              onClick={restore}
              disabled={!confirmed || busy === 'restore'}
            >
              {busy === 'restore' ? 'Restoring…' : 'Restore backup'}
            </button>
          </>
        ) : null}
      </section>
    </div>
  );
}
