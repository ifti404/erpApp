import { useState } from 'react';
import { api, type RangeKey } from '../api';
import { money } from '../format';
import { useApi } from '../hooks';
import { navigate } from '../router';
import { Empty, Icon, PageHeader, Segmented, Spinner, Stat } from '../ui';

const RANGE_OPTIONS: { value: RangeKey; label: string }[] = [
  { value: 'today', label: 'Today' },
  { value: '7d', label: '7 days' },
  { value: '30d', label: '30 days' },
];

export default function DashboardPage() {
  const [range, setRange] = useState<RangeKey>('today');
  const { data, error, loading } = useApi(() => api.dashboard(range), [range]);

  return (
    <div className="page">
      <PageHeader
        title="Dashboard"
        subtitle="How the shop is doing right now."
        actions={
          <button className="btn btn-primary" type="button" onClick={() => navigate('/sell')}>
            <Icon name="plus" size={16} /> New sale
          </button>
        }
      />

      <div className="toolbar">
        <Segmented value={range} options={RANGE_OPTIONS} onChange={setRange} />
      </div>

      {error ? <div className="banner banner-error">{error}</div> : null}
      {!data && loading ? <Spinner /> : null}

      {data ? (
        <>
          <div className="stat-grid">
            <Stat
              label="Revenue"
              value={money(data.totals.revenueCents)}
              sub={`${data.totals.salesCount} sale${data.totals.salesCount === 1 ? '' : 's'}`}
            />
            <Stat
              label="Gross profit"
              value={money(data.totals.profitCents)}
              sub={`cost ${money(data.totals.costCents)}`}
              tone="good"
            />
            <Stat
              label="Expenses"
              value={money(data.totals.expensesCents)}
              sub={
                data.totals.courierChargeCents > 0
                  ? `+ ${money(data.totals.courierChargeCents)} courier fees`
                  : 'rent, transport, packaging…'
              }
              tone={data.totals.expensesCents > 0 ? 'warn' : undefined}
            />
            <Stat
              label="Net profit"
              value={money(data.totals.netProfitCents)}
              sub="after expenses & courier fees"
              tone={data.totals.netProfitCents >= 0 ? 'good' : 'bad'}
            />
            <Stat
              label="Owed to you"
              value={money(data.receivables.owedCents)}
              sub={`${data.receivables.debtorCount} customer${data.receivables.debtorCount === 1 ? '' : 's'}`}
              tone={data.receivables.owedCents > 0 ? 'warn' : undefined}
            />
            <Stat
              label="Overdue 30+ days"
              value={money(data.receivables.overdueCents)}
              sub={data.receivables.overdueCents > 0 ? 'Follow up on these' : 'Nothing overdue'}
              tone={data.receivables.overdueCents > 0 ? 'bad' : undefined}
            />
          </div>

          <div className="columns">
            <section className="card">
              <div className="card-head">
                <h2>How they paid</h2>
                <span className="muted small">
                  {range === 'today' ? 'Today' : range === '7d' ? 'Last 7 days' : 'Last 30 days'}
                </span>
              </div>
              <div className="split">
                {[
                  { label: 'Paid up front', cls: 'cash', cents: data.totals.advanceCents },
                  { label: 'Cash on delivery', cls: 'transfer', cents: data.totals.codCents },
                  { label: 'Still due', cls: 'credit', cents: data.totals.dueCents },
                ].map((row) => {
                  const total = Math.max(data.totals.revenueCents, 1);
                  return (
                    <div className="split-row" key={row.label}>
                      <div className="split-top">
                        <span>{row.label}</span>
                        <strong>{money(row.cents)}</strong>
                      </div>
                      <div className="split-track">
                        <div
                          className={`split-fill split-${row.cls}`}
                          style={{ width: `${Math.round((row.cents / total) * 100)}%` }}
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
              {data.totals.discountCents > 0 ? (
                <p className="muted small">Discounts given: {money(data.totals.discountCents)}</p>
              ) : null}
            </section>

            <section className="card">
              <div className="card-head">
                <h2>Sales trend</h2>
                <span className="muted small">{data.days > 1 ? 'Daily revenue' : 'Today'}</span>
              </div>
              {data.days > 1 ? (
                <div className="chart">
                  {data.series.map((point, index) => {
                    const max = Math.max(...data.series.map((entry) => entry.revenueCents), 1);
                    const height = Math.max(3, (point.revenueCents / max) * 100);
                    const showLabel = data.days <= 7 || index % 5 === 0 || index === data.series.length - 1;
                    return (
                      <div className="chart-col" key={point.day} title={`${point.day}: ${money(point.revenueCents)}`}>
                        <div className="chart-bar" style={{ height: `${height}%` }} />
                        <span className="chart-label">{showLabel ? point.day.slice(8) : ''}</span>
                      </div>
                    );
                  })}
                </div>
              ) : (
                <div className="today-total">
                  <span className="today-value">{money(data.totals.revenueCents)}</span>
                  <span className="muted small">
                    {data.totals.salesCount} sale{data.totals.salesCount === 1 ? '' : 's'} today
                  </span>
                </div>
              )}
            </section>
          </div>

          <div className="columns">
            <section className="card">
              <div className="card-head">
                <h2>Best sellers</h2>
                <span className="muted small">By revenue</span>
              </div>
              {data.topProducts.length === 0 ? (
                <Empty>No sales in this period yet.</Empty>
              ) : (
                <ul className="plain-list">
                  {data.topProducts.map((product) => (
                    <li key={product.name} className="plain-row">
                      <span className="list-title">{product.name}</span>
                      <span className="muted small">
                        {product.qty} sold · {money(product.profitCents)} profit
                      </span>
                      <strong>{money(product.revenueCents)}</strong>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <section className="card">
              <div className="card-head">
                <h2>Low stock</h2>
                <button type="button" className="link-btn" onClick={() => navigate('/products')}>
                  Manage
                </button>
              </div>
              {data.lowStock.length === 0 ? (
                <Empty>Stock levels look healthy.</Empty>
              ) : (
                <>
                  <ul className="plain-list">
                    {data.lowStock.map((product) => (
                      <li key={product.id} className="plain-row">
                        <span className="list-title">{product.name}</span>
                        <span className={`badge ${product.stock <= 0 ? 'badge-bad' : 'badge-warn'}`}>
                          {product.stock <= 0 ? 'Out of stock' : `${product.stock} left`}
                        </span>
                      </li>
                    ))}
                  </ul>
                  <button
                    type="button"
                    className="btn btn-soft btn-block card-action"
                    onClick={() => navigate('/purchases?draft=low')}
                  >
                    Start a purchase for these
                  </button>
                </>
              )}
            </section>
          </div>

          <section className="card">
            <div className="card-head">
              <h2>Who owes you</h2>
              <button type="button" className="link-btn" onClick={() => navigate('/customers')}>
                All customers
              </button>
            </div>
            {data.receivables.debtors.length === 0 ? (
              <Empty>Nobody owes you anything. </Empty>
            ) : (
              <ul className="plain-list">
                {data.receivables.debtors.map((debtor) => (
                  <li key={debtor.id}>
                    <button type="button" className="plain-row row-button" onClick={() => navigate(`/customers/${debtor.id}`)}>
                      <span className="list-title">{debtor.name}</span>
                      <span className="muted small">{debtor.phone || '—'}</span>
                      <span className="row-end">
                        <strong>{money(debtor.balanceCents)}</strong>
                        {debtor.overdueCents > 0 ? (
                          <span className="badge badge-bad">{money(debtor.overdueCents)} overdue</span>
                        ) : null}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      ) : null}
    </div>
  );
}
