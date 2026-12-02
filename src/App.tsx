import { useEffect, useState, type FormEvent } from 'react';
import { api, type SessionInfo } from './api';
import { navigate, usePath } from './router';
import { Icon, Spinner } from './ui';
import AuthPage from './pages/Auth';
import DashboardPage from './pages/Dashboard';
import SellPage from './pages/Sell';
import ProductsPage from './pages/Products';
import CustomersPage from './pages/Customers';
import CustomerDetailPage from './pages/CustomerDetail';
import SalesPage from './pages/Sales';
import PurchasesPage from './pages/Purchases';
import ExpensesPage from './pages/Expenses';
import SettingsPage from './pages/Settings';
import BackupPage from './pages/Backup';

const NAV = [
  { path: '/', label: 'Dashboard', icon: 'home', title: 'Dashboard' },
  { path: '/sell', label: 'Sell', icon: 'cart', title: 'Sell' },
  { path: '/sales', label: 'Sales', icon: 'receipt', title: 'Sales' },
  { path: '/purchases', label: 'Purchases', icon: 'truck', title: 'Purchases' },
  { path: '/expenses', label: 'Expenses', icon: 'wallet', title: 'Expenses' },
  { path: '/products', label: 'Products', icon: 'box', title: 'Products' },
  { path: '/customers', label: 'Customers', icon: 'users', title: 'Customers' },
  { path: '/backup', label: 'Import / export', icon: 'download', title: 'Import & export' },
  { path: '/settings', label: 'Settings', icon: 'gear', title: 'Settings' },
];

const MOBILE_NAV = NAV.filter((item) => item.path !== '/settings' && item.path !== '/backup');

export default function App() {
  const [session, setSession] = useState<SessionInfo | null>(null);
  const [bootError, setBootError] = useState('');
  const path = usePath();

  useEffect(() => {
    api
      .session()
      .then(setSession)
      .catch((error: Error) => setBootError(error.message));
  }, []);

  useEffect(() => {
    const onUnauthorized = () => {
      setSession((current) => (current ? { ...current, user: null } : current));
    };
    window.addEventListener('sd:unauthorized', onUnauthorized);
    return () => window.removeEventListener('sd:unauthorized', onUnauthorized);
  }, []);

  if (bootError) {
    return (
      <div className="boot">
        <div className="boot-box">
          <h1>Can’t reach the shop</h1>
          <p className="muted">{bootError}</p>
          <button className="btn btn-primary" onClick={() => window.location.reload()}>
            Try again
          </button>
        </div>
      </div>
    );
  }

  if (!session) {
    return (
      <div className="boot">
        <Spinner />
      </div>
    );
  }

  if (session.needsSetup) return <AuthPage mode="setup" onDone={setSession} />;
  if (!session.user) return <AuthPage mode="login" onDone={setSession} />;

  const active = NAV.find((item) => item.path === path) ?? null;
  const isCustomerDetail = /^\/customers\/\d+$/.test(path);
  const title = isCustomerDetail ? 'Customer' : (active?.title ?? 'ShopDesk');

  const currentSession: SessionInfo = session;

  function renderPage() {
    const detail = path.match(/^\/customers\/(\d+)$/);
    if (detail) return <CustomerDetailPage id={Number(detail[1])} />;
    switch (path) {
      case '/sell':
        return <SellPage />;
      case '/products':
        return <ProductsPage />;
      case '/customers':
        return <CustomersPage />;
      case '/sales':
        return <SalesPage />;
      case '/purchases':
        return <PurchasesPage />;
      case '/expenses':
        return <ExpensesPage />;
      case '/backup':
        return <BackupPage />;
      case '/settings':
        return <SettingsPage session={currentSession} setSession={setSession} />;
      default:
        return <DashboardPage />;
    }
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="sidebar-top">
          <div className="brandmark brandmark-sm" aria-hidden="true">
            <Icon name="receipt" size={18} />
          </div>
          <div>
            <div className="brand-name">{session.shop.name}</div>
            <div className="brand-sub">ShopDesk</div>
          </div>
        </div>
        <nav className="nav">
          {NAV.map((item) => (
            <button
              key={item.path}
              type="button"
              className={item.path === path || (item.path === '/customers' && isCustomerDetail) ? 'nav-item active' : 'nav-item'}
              onClick={() => navigate(item.path)}
            >
              <Icon name={item.icon} size={18} />
              <span>{item.label}</span>
            </button>
          ))}
        </nav>
        <div className="sidebar-foot">
          <div className="avatar">{session.user.name?.[0]?.toUpperCase() ?? '•'}</div>
          <div className="sidebar-user">
            <span className="sidebar-user-name">{session.user.name || 'Owner'}</span>
            <span className="sidebar-user-mail">{session.user.email}</span>
          </div>
        </div>
      </aside>

      <div className="main">
        <header className="topbar">
          <button type="button" className="topbar-shop" onClick={() => navigate('/')}>
            {session.shop.name}
          </button>
          <button type="button" className="icon-btn" onClick={() => navigate('/settings')} aria-label="Settings">
            <Icon name="gear" size={20} />
          </button>
        </header>
        <div className="page-wrap">{renderPage()}</div>
      </div>

      <nav className="tabbar" aria-label="Main">
        {MOBILE_NAV.map((item) => (
          <button
            key={item.path}
            type="button"
            className={`tab${item.path === path || (item.path === '/customers' && isCustomerDetail) ? ' active' : ''}`}
            onClick={() => navigate(item.path)}
          >
            <Icon name={item.icon} size={21} />
            <span>{item.label}</span>
          </button>
        ))}
      </nav>
      <span className="sr-only" aria-live="polite">
        {title}
      </span>
    </div>
  );
}
