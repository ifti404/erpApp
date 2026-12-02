import { useState, type FormEvent } from 'react';
import { api, type SessionInfo } from '../api';
import { Field, Icon } from '../ui';

export default function AuthPage({ mode, onDone }: { mode: 'setup' | 'login'; onDone: (session: SessionInfo) => void }) {
  const [shopName, setShopName] = useState('');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const setup = mode === 'setup';

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError('');
    if (setup && password !== confirm) {
      setError('Passwords do not match.');
      return;
    }
    setBusy(true);
    try {
      const session = setup
        ? await api.setup({ shopName, name, email, password })
        : await api.login(email, password);
      onDone(session);
    } catch (caught) {
      setError((caught as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="auth">
      <div className="auth-card">
        <div className="brandmark" aria-hidden="true">
          <Icon name="receipt" size={22} />
        </div>
        <h1>{setup ? 'Set up your shop' : 'Welcome back'}</h1>
        <p className="muted auth-lead">
          {setup
            ? 'One login for the shop. Sales, stock and customer credit all live here.'
            : 'Sign in to record sales and see how the shop is doing.'}
        </p>
        <form onSubmit={submit} className="auth-form">
          {setup ? (
            <>
              <Field label="Shop name">
                <input
                  className="input"
                  value={shopName}
                  onChange={(event) => setShopName(event.target.value)}
                  placeholder="e.g. Rahman Traders"
                  autoComplete="organization"
                  required
                />
              </Field>
              <Field label="Your name">
                <input
                  className="input"
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                  placeholder="Your name"
                  autoComplete="name"
                />
              </Field>
            </>
          ) : null}
          <Field label="Email">
            <input
              className="input"
              type="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder="you@example.com"
              autoComplete="username"
              required
            />
          </Field>
          <Field label="Password" hint={setup ? 'At least 8 characters.' : undefined}>
            <input
              className="input"
              type="password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              autoComplete={setup ? 'new-password' : 'current-password'}
              required
              minLength={8}
            />
          </Field>
          {setup ? (
            <Field label="Confirm password">
              <input
                className="input"
                type="password"
                value={confirm}
                onChange={(event) => setConfirm(event.target.value)}
                autoComplete="new-password"
                required
                minLength={8}
              />
            </Field>
          ) : null}
          {error ? <p className="form-error">{error}</p> : null}
          <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
            {busy ? 'Please wait…' : setup ? 'Create account' : 'Sign in'}
          </button>
        </form>
        <p className="auth-foot">Prices are shown in Bangladeshi Taka (৳).</p>
      </div>
    </div>
  );
}
