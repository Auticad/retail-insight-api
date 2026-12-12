import { Link, NavLink } from 'react-router-dom';
import { IconBuildingStore, IconInfoCircle, IconLogout, IconShieldLock, IconUser } from '@tabler/icons-react';

export default function Layout({ me, onLogout, children }) {
  return (
    <div className="page">
      <header className="navbar navbar-expand-md d-print-none">
        <div className="container-xl">
          <Link to="/" className="navbar-brand d-flex align-items-center gap-2">
            <IconBuildingStore size={26} className="text-primary" />
            <span className="fw-bold">Retail Insight</span>
          </Link>
          <div className="navbar-nav flex-row ms-auto align-items-center gap-3">
            <NavLink to="/info" className="nav-link px-0 d-flex align-items-center gap-1">
              <IconInfoCircle size={18} /> Informazioni
            </NavLink>
            <span className="badge bg-blue-lt d-flex align-items-center gap-1" title={me.admin ? 'Amministratore' : 'Utente'}>
              {me.admin ? <IconShieldLock size={14} /> : <IconUser size={14} />} {me.username}
            </span>
            <button className="btn btn-sm btn-outline-secondary" onClick={onLogout}>
              <IconLogout size={16} className="me-1" /> Esci
            </button>
          </div>
        </div>
      </header>
      <div className="page-wrapper">
        <div className="page-body mt-3">
          <div className="container-xl">{children}</div>
        </div>
        <footer className="footer footer-transparent d-print-none">
          <div className="container-xl text-secondary small">
            Esercizio didattico del corso Java e AI · I dati sono di prova · Le risposte del chatbot sono generate da un modello: verifica le cifre importanti.
          </div>
        </footer>
      </div>
    </div>
  );
}
