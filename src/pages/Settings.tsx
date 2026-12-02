import { useState, type FormEvent } from 'react';
import { api, type SessionInfo } from '../api';
import { navigate } from '../router';
import { Field, PageHeader } from '../ui';

export default function SettingsPage({
  session,
  setSession,
}: {
  session: SessionInfo;
  setSession: (session: SessionInfo) => void;
}) {
  const [shopName, setShopName] = useState(session.shop.name);
  const [shopSaved, setShopSaved] = useState('');
  const [shopError, setShopError] = useState('');
  const [shopBusy, setShopBusy] = useState(false);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordMessage, setPasswordMessage] = useState('');
  const [passwordError, setPasswordError] = useState('');
  const [passwordBusy, setPasswordBusy] = useState(false);

  async function saveShop(event: FormEvent) {
    event.preventDefault();
    setShopError('');
    setShopSaved('');
    setShopBusy(true);
    try {
      const result = await api.renameShop(shopName.trim());
      setSession({ ...session, shop: result.shop });
      setShopSaved('Shop name updated.');
    } catch (caught) {
      setShopError((caught as Error).message);
    } finally {
      setShopBusy(false);
    }
  }

  async function savePassword(event: FormEvent) {
    event.preventDefault();
    setPasswordError('');
    setPasswordMessage('');
    if (newPassword !== confirmPassword) {
      setPasswordError('New passwords do not match.');
      return;
    }
    setPasswordBusy(true);
    try {
      await api.changePassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setPasswordMessage('Password changed.');
    } catch (caught) {
      setPasswordError((caught as Error).message);
    } finally {
      setPasswordBusy(false);
    }
  }

  async function signOut() {
    await api.logout();
    setSession({ ...session, user: null });
  }

  return (
    <div className="page">
      <PageHeader title="Settings" subtitle="Shop details and your login." />

      <section className="card card-form">
        <div className="card-head">
          <h2>Shop</h2>
        </div>
        <form onSubmit={saveShop} className="stack">
          <Field label="Shop name">
            <input className="input" value={shopName} onChange={(event) => setShopName(event.target.value)} required />
          </Field>
          {shopError ? <p className="form-error">{shopError}</p> : null}
          {shopSaved ? <p className="form-success">{shopSaved}</p> : null}
          <button type="submit" className="btn btn-primary" disabled={shopBusy}>
            {shopBusy ? 'Saving…' : 'Save shop name'}
          </button>
        </form>
      </section>

      <section className="card card-form">
        <div className="card-head">
          <h2>Your login</h2>
        </div>
        <p className="muted small">Signed in as {session.user?.email}</p>
        <form onSubmit={savePassword} className="stack">
          <Field label="Current password">
            <input
              className="input"
              type="password"
              value={currentPassword}
              onChange={(event) => setCurrentPassword(event.target.value)}
              autoComplete="current-password"
              required
            />
          </Field>
          <Field label="New password" hint="At least 8 characters.">
            <input
              className="input"
              type="password"
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
              autoComplete="new-password"
              minLength={8}
              required
            />
          </Field>
          <Field label="Confirm new password">
            <input
              className="input"
              type="password"
              value={confirmPassword}
              onChange={(event) => setConfirmPassword(event.target.value)}
              autoComplete="new-password"
              minLength={8}
              required
            />
          </Field>
          {passwordError ? <p className="form-error">{passwordError}</p> : null}
          {passwordMessage ? <p className="form-success">{passwordMessage}</p> : null}
          <button type="submit" className="btn btn-primary" disabled={passwordBusy}>
            {passwordBusy ? 'Saving…' : 'Change password'}
          </button>
        </form>
      </section>

      <section className="card card-form">
        <div className="card-head">
          <h2>Import & export</h2>
        </div>
        <p className="muted small">
          Download a copy of every product, order and payment, or restore one into a fresh shop.
        </p>
        <button type="button" className="btn btn-ghost" onClick={() => navigate('/backup')}>
          Open import & export
        </button>
      </section>

      <section className="card card-form">
        <div className="card-head">
          <h2>Sign out</h2>
        </div>
        <p className="muted small">You will need your email and password to sign back in.</p>
        <button type="button" className="btn btn-ghost" onClick={signOut}>
          Sign out
        </button>
      </section>
    </div>
  );
}
