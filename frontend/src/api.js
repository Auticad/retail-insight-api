// Tutte le chiamate al server passano da qui: cookie di sessione (HttpOnly, non leggibile da JavaScript),
// token CSRF nell'intestazione per ogni richiesta che modifica qualcosa, errori in un formato unico.

export class ApiError extends Error {
  constructor(status, message, data) {
    super(message);
    this.status = status;
    this.data = data;
  }
}

function csrfCookie() {
  const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return m ? decodeURIComponent(m[1]) : null;
}

export async function ensureCsrf() {
  if (!csrfCookie()) {
    await fetch('/api/auth/csrf', { credentials: 'same-origin' });
  }
}

async function readError(res) {
  let data = null;
  try {
    data = await res.json();
  } catch {
    /* corpo vuoto o non JSON */
  }
  const msg = data?.detail || data?.error || data?.title || `Errore ${res.status}`;
  return new ApiError(res.status, msg, data);
}

export async function api(method, path, { query, body } = {}) {
  const url = new URL(path, window.location.origin);
  Object.entries(query || {}).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, v);
  });
  const headers = { Accept: 'application/json' };
  if (method !== 'GET') {
    await ensureCsrf();
    const t = csrfCookie();
    if (t) headers['X-XSRF-TOKEN'] = t;
  }
  let payload;
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const res = await fetch(url, { method, headers, body: payload, credentials: 'same-origin' });
  if (res.status === 401 && !path.startsWith('/api/auth/login')) {
    window.dispatchEvent(new Event('auth-lost'));
  }
  if (!res.ok) throw await readError(res);
  if (res.status === 204) return null;
  return res.json();
}

export async function download(path, query) {
  const url = new URL(path, window.location.origin);
  Object.entries(query || {}).forEach(([k, v]) => v && url.searchParams.set(k, v));
  const res = await fetch(url, { credentials: 'same-origin' });
  if (!res.ok) throw await readError(res);
  const cd = res.headers.get('Content-Disposition') || '';
  const name = (cd.match(/filename="?([^";]+)"?/) || [])[1] || 'export.csv';
  const blob = await res.blob();
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  return name;
}

export async function login(username, password) {
  await ensureCsrf();
  const res = await fetch('/api/auth/login', {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'X-XSRF-TOKEN': csrfCookie() || '' },
    body: new URLSearchParams({ username, password }),
  });
  if (!res.ok) throw await readError(res);
  return res.json();
}

export async function logout() {
  await ensureCsrf();
  await fetch('/api/auth/logout', {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'X-XSRF-TOKEN': csrfCookie() || '' },
  });
}
