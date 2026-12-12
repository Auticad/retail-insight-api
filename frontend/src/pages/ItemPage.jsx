import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { IconArrowLeft, IconDownload, IconLock, IconPlayerPlay } from '@tabler/icons-react';
import { api, download } from '../api.js';
import Result from '../components/Result.jsx';
import ChatPage from './ChatPage.jsx';

function initialValues(action) {
  const v = {};
  action.params.forEach((p) => { v[p.name] = p.defaultValue ?? ''; });
  return v;
}

function ParamField({ param, value, onChange }) {
  const id = `p-${param.name}`;
  const common = { id, className: 'form-control', value, onChange: (e) => onChange(e.target.value), required: param.required };
  return (
    <div className="mb-3">
      <label className="form-label" htmlFor={id}>{param.label}</label>
      {param.type === 'select' ? (
        <select {...common} className="form-select">
          {(param.options || []).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      ) : param.type === 'textarea' ? (
        <textarea {...common} rows={3} />
      ) : (
        <input {...common} type={param.type === 'number' ? 'number' : param.type} step={param.type === 'number' ? 'any' : undefined} />
      )}
    </div>
  );
}

function ActionForm({ action, me }) {
  const [values, setValues] = useState(() => initialValues(action));
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const blocked = action.adminOnly && !me.admin;

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    setResult(null);
    try {
      let path = action.path;
      const query = {};
      const body = {};
      action.params.forEach((p) => {
        const raw = values[p.name];
        if (p.in === 'path') path = path.replace(`{${p.name}}`, encodeURIComponent(raw));
        else if (p.in === 'body') { if (!(p.type === 'date' && raw === '')) body[p.name] = raw === 'true' ? true : raw === 'false' ? false : raw; }
        else query[p.name] = raw;
      });
      if (action.download) {
        await download(path, query);
        setResult({ type: 'pairs', title: 'File scaricato', rows: [{ label: 'Stato', value: 'Il download è partito: controlla la cartella Download.', format: 'text' }], notes: [] });
      } else if (action.method === 'GET') {
        setResult(await api('GET', path, { query }));
      } else {
        setResult(await api(action.method, path, { body }));
      }
    } catch (err) {
      setError(err.message || 'Operazione non riuscita.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="mb-4">
      <form className="card" onSubmit={submit}>
        <div className="card-body">
          {action.params.length > 0 && (
            <div className="row">
              {action.params.map((p) => (
                <div className={p.type === 'textarea' ? 'col-12' : 'col-md-6 col-lg-4'} key={p.name}>
                  <ParamField param={p} value={values[p.name]} onChange={(val) => setValues((s) => ({ ...s, [p.name]: val }))} />
                </div>
              ))}
            </div>
          )}
          <div className="d-flex align-items-center gap-3">
            <button className="btn btn-primary" type="submit" disabled={busy || blocked}>
              {blocked ? <IconLock size={18} className="me-1" /> : action.download ? <IconDownload size={18} className="me-1" /> : <IconPlayerPlay size={18} className="me-1" />}
              {busy ? 'Attendi…' : action.label}
            </button>
            {blocked && <span className="text-secondary small">Riservato agli amministratori.</span>}
            {busy && <span className="spinner-border spinner-border-sm" />}
          </div>
        </div>
      </form>
      {error && <div className="alert alert-danger mt-3" role="alert">{error}</div>}
      <Result result={result} />
    </div>
  );
}

export default function ItemPage({ menu, me }) {
  const { key } = useParams();
  const [, force] = useState(0);
  useEffect(() => { window.scrollTo(0, 0); force((n) => n + 1); }, [key]);
  if (!menu) return <div className="text-center py-5"><div className="spinner-border" /></div>;
  const item = menu.items.find((i) => i.key === key);
  if (!item) return <div className="alert alert-warning">Voce non trovata.</div>;
  return (
    <>
      <div className="page-header mb-3">
        <Link to="/" className="text-secondary d-inline-flex align-items-center gap-1 mb-2"><IconArrowLeft size={16} /> Tutte le funzioni</Link>
        <h2 className="page-title">{item.title}</h2>
        <div className="text-secondary">{item.summary}</div>
      </div>
      {item.kind === 'chat'
        ? <ChatPage key={item.key} mode={item.key === 'agente' ? 'agent' : 'assistant'} />
        : item.actions.map((a, i) => <ActionForm key={`${item.key}-${i}`} action={a} me={me} />)}
    </>
  );
}
