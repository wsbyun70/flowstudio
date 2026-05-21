import { useState } from 'react';
import { api } from '../api/restClient';
import type { AuthUser } from '../types';

interface Props {
  onLogin: (user: AuthUser) => void;
}

export function LoginScreen({ onLogin }: Props) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      const user = await api.login(username, password);
      onLogin(user);
    } catch (err: unknown) {
      setError((err as Error).message || 'Login failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="login-screen">
      <form className="login-card" onSubmit={submit}>
        <div className="login-title">FlowStudio</div>
        <div className="login-subtitle">Sign in to continue</div>

        <label className="login-label">
          Username
          <input
            className="login-input"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            autoFocus
            autoComplete="username"
            required
          />
        </label>

        <label className="login-label">
          Password
          <input
            className="login-input"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete="current-password"
            required
          />
        </label>

        {error && <div className="login-error">{error}</div>}

        <button className="primary login-submit" type="submit" disabled={busy}>
          {busy ? 'Signing in...' : 'Sign In'}
        </button>

        <div className="login-hint">
          <b>Demo accounts:</b>
          <div>admin / admin123 (full access)</div>
          <div>user / user123 (own graphs only)</div>
        </div>
      </form>
    </div>
  );
}
