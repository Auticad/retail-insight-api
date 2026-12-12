import { useState } from 'react';
import { IconBuildingStore, IconLock } from '@tabler/icons-react';
import { login } from '../api.js';

export default function Login({ onLoggedIn }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await login(username.trim(), password);
      setPassword('');                      // la password non resta nello stato dell'applicazione
      await onLoggedIn();
    } catch (err) {
      setPassword('');
      setError(err.message || 'Accesso non riuscito.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page page-center">
      <div className="container container-tight py-4">
        <div className="text-center mb-4">
          <IconBuildingStore size={44} className="text-primary" />
          <h1 className="h2 mt-2">Retail Insight</h1>
          <div className="text-secondary">Analisi vendite e assistente AI per una catena di negozi</div>
        </div>
        <form className="card card-md" onSubmit={submit} autoComplete="on">
          <div className="card-body">
            <h2 className="card-title text-center mb-4">Accedi</h2>
            {error && <div className="alert alert-danger" role="alert">{error}</div>}
            <div className="mb-3">
              <label className="form-label" htmlFor="username">Utente</label>
              <input id="username" name="username" className="form-control" autoComplete="username" required maxLength={50}
                     value={username} onChange={(e) => setUsername(e.target.value)} autoFocus />
            </div>
            <div className="mb-3">
              <label className="form-label" htmlFor="password">Password</label>
              <input id="password" name="password" type="password" className="form-control" autoComplete="current-password" required
                     maxLength={200} value={password} onChange={(e) => setPassword(e.target.value)} />
            </div>
            <div className="form-footer">
              <button type="submit" className="btn btn-primary w-100" disabled={busy}>
                <IconLock size={18} className="me-1" /> {busy ? 'Accesso in corso…' : 'Accedi'}
              </button>
            </div>
          </div>
        </form>
        <div className="text-center text-secondary small mt-3">
          Dopo 5 tentativi falliti l'account si blocca per 15 minuti. La sessione è un cookie protetto: la password non viene salvata nel browser.
        </div>
      </div>
    </div>
  );
}
