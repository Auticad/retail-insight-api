import { useCallback, useEffect, useState } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { api, logout } from './api.js';
import Layout from './components/Layout.jsx';
import Login from './pages/Login.jsx';
import Home from './pages/Home.jsx';
import ItemPage from './pages/ItemPage.jsx';
import Info from './pages/Info.jsx';

export default function App() {
  const [me, setMe] = useState(undefined);      // undefined = sto controllando, null = non autenticato
  const [menu, setMenu] = useState(null);

  const load = useCallback(async () => {
    try {
      const user = await api('GET', '/api/auth/me');
      setMe(user);
      setMenu(await api('GET', '/api/menu'));
    } catch {
      setMe(null);
      setMenu(null);
    }
  }, []);

  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    const onLost = () => { setMe(null); setMenu(null); };
    window.addEventListener('auth-lost', onLost);
    return () => window.removeEventListener('auth-lost', onLost);
  }, []);

  const doLogout = async () => {
    await logout();
    setMe(null);
    setMenu(null);
  };

  if (me === undefined) {
    return <div className="page page-center"><div className="container text-center"><div className="spinner-border" role="status" /></div></div>;
  }
  if (me === null) {
    return <Login onLoggedIn={load} />;
  }
  return (
    <Layout me={me} onLogout={doLogout}>
      <Routes>
        <Route path="/" element={<Home menu={menu} me={me} />} />
        <Route path="/voce/:key" element={<ItemPage menu={menu} me={me} />} />
        <Route path="/info" element={<Info menu={menu} />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Layout>
  );
}
