import { useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import {
  IconAlertTriangle, IconBell, IconBook2, IconBuildingWarehouse, IconCalculator, IconCategory, IconChartBar, IconChartDots,
  IconCloudRain, IconCoin, IconDatabase, IconDatabaseImport, IconDownload, IconFileAnalytics, IconFileSearch, IconFileText,
  IconHistory, IconListDetails, IconLock, IconMessageChatbot, IconMessages, IconNews, IconPackage, IconPencil, IconPercentage,
  IconReportAnalytics, IconSearch, IconSparkles, IconStar, IconSunrise, IconTags, IconTrophy, IconTruckDelivery,
} from '@tabler/icons-react';
import { api } from '../api.js';

// icone per nome breve della voce: il numero della voce non compare più in nessun punto dell'interfaccia
const ICONS = {
  'report-settimanale': IconChartBar, 'fatturato-per-negozio': IconBuildingWarehouse, 'classifica-prodotti': IconTrophy,
  'margine-per-categoria': IconCategory, 'confronto-periodi': IconReportAnalytics, 'meteo-e-vendite': IconCloudRain,
  'analisi-database': IconFileAnalytics, catalogo: IconListDetails, 'kpi-prodotto': IconPackage, 'sconto-scontrino': IconPercentage,
  'simulatore-promozioni': IconTags, calcolatrice: IconCalculator, 'soglia-riordino': IconTruckDelivery, 'vendita-banco': IconCoin,
  'esporta-csv': IconDownload, bacheca: IconNews, assistente: IconMessages, agente: IconMessageChatbot, briefing: IconSunrise,
  anomalie: IconChartDots, 'cerca-documenti': IconFileSearch, 'bozza-avviso': IconPencil, 'commento-kpi': IconSparkles,
  'report-mensile': IconFileText, recensioni: IconStar, 'sorgente-dati': IconDatabase, 'importa-csv': IconDatabaseImport,
  'indicizza-documenti': IconBook2, 'registro-attivita': IconHistory,
};
const GROUP_ORDER = ['Analisi', 'Prodotti', 'Operazioni', 'Intelligenza artificiale', 'Amministrazione'];
const CHAT_KEYS = ['assistente', 'agente'];

function Hero({ menu }) {
  const [quota, setQuota] = useState(null);
  useEffect(() => { api('GET', '/api/chat/quota').then(setQuota).catch(() => {}); }, []);
  const agent = menu.items.find((i) => i.key === 'agente');
  return (
    <div className="card hero-card mb-3">
      <div className="card-body d-flex flex-wrap align-items-center gap-3">
        <span className="avatar avatar-lg bg-primary text-white"><IconMessages size={28} /></span>
        <div className="flex-fill">
          <h3 className="mb-1">Chiedi qualcosa</h3>
          <div className="text-secondary">
            L'assistente risponde sui dati di vendita e sulle regole aziendali, e rifiuta tutto il resto.
            {quota && <> Ti restano <b>{quota.remaining}</b> domande{quota.limit ? <> su {quota.limit}</> : null} oggi.</>}
          </div>
        </div>
        <div className="d-flex gap-2 flex-wrap">
          <Link to="/voce/assistente" className="btn btn-primary"><IconMessages size={18} className="me-1" /> Apri l'assistente</Link>
          {agent && <Link to="/voce/agente" className="btn btn-outline-primary"><IconMessageChatbot size={18} className="me-1" /> Agente con memoria</Link>}
        </div>
      </div>
    </div>
  );
}

function Board() {
  const [notices, setNotices] = useState(null);
  useEffect(() => { api('GET', '/api/board/latest').then(setNotices).catch(() => setNotices([])); }, []);
  return (
    <div className="card mb-3">
      <div className="card-header">
        <h3 className="card-title d-flex align-items-center gap-2"><IconBell size={18} /> In bacheca</h3>
        <div className="card-actions"><Link to="/voce/bacheca">Tutti gli avvisi</Link></div>
      </div>
      <div className="list-group list-group-flush">
        {notices === null && <div className="list-group-item text-secondary">Caricamento…</div>}
        {notices && notices.length === 0 && <div className="list-group-item text-secondary">Nessun avviso attivo.</div>}
        {notices && notices.map((n) => (
          <div className="list-group-item" key={n.id}>
            <div className="d-flex align-items-center gap-2">
              {n.level === 'IMPORTANTE' && <span className="badge bg-red-lt"><IconAlertTriangle size={12} className="me-1" />Importante</span>}
              <span className="fw-bold">{n.title}</span>
              <span className="text-secondary small ms-auto">{String(n.createdAt).slice(0, 10)}</span>
            </div>
            {/* testo semplice: React lo mostra come testo, senza interpretarlo */}
            <div className="text-secondary small notice-body">{n.body}</div>
          </div>
        ))}
      </div>
    </div>
  );
}

function MenuCard({ item, me }) {
  const Icon = ICONS[item.key] || IconPackage;
  const anyAdmin = item.actions.some((a) => a.adminOnly);
  const allAdmin = item.actions.length > 0 && item.actions.every((a) => a.adminOnly);
  const lockText = allAdmin ? 'Riservata agli amministratori' : 'Una parte è riservata agli amministratori';
  return (
    <Link to={`/voce/${item.key}`} className="card card-link menu-card text-decoration-none" aria-label={item.title}>
      <div className="card-body">
        <div className="d-flex align-items-center gap-3 mb-2">
          <span className="avatar bg-primary-lt flex-shrink-0"><Icon size={22} /></span>
          <div className="fw-bold card-title-line flex-fill" title={item.title}>{item.title}</div>
          <span className="d-flex gap-1 flex-shrink-0">
            {item.ai && <span className="text-purple" title="Usa l'intelligenza artificiale (OpenAI)" role="img" aria-label="Usa l'intelligenza artificiale"><IconSparkles size={16} /></span>}
            {anyAdmin && <span className={allAdmin && !me.admin ? 'text-red' : 'text-yellow'} title={lockText} role="img" aria-label={lockText}><IconLock size={16} /></span>}
          </span>
        </div>
        <div className="text-secondary small summary-clamp">{item.summary}</div>
      </div>
    </Link>
  );
}

export default function Home({ menu, me }) {
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState('');
  const groups = useMemo(() => {
    if (!menu) return [];
    return GROUP_ORDER.map((g) => [g, menu.items.filter((i) => i.group === g && !CHAT_KEYS.includes(i.key))]).filter(([, items]) => items.length);
  }, [menu]);
  if (!menu) return <div className="text-center py-5"><div className="spinner-border" /></div>;

  const wanted = params.get('g');
  const active = groups.some(([g]) => g === wanted) ? wanted : groups[0]?.[0];
  const q = filter.trim().toLowerCase();
  const shown = q
    ? groups.flatMap(([, items]) => items).filter((i) => `${i.title} ${i.summary}`.toLowerCase().includes(q))
    : (groups.find(([g]) => g === active)?.[1] || []);

  return (
    <>
      <div className="page-header mb-3">
        <h2 className="page-title">Le funzioni</h2>
        <div className="text-secondary">
          Dati di vendita dal {menu.periodFrom} al {menu.periodTo} · sorgente in uso: <span className="badge bg-azure-lt">{menu.source}</span>
        </div>
      </div>
      <Hero menu={menu} />
      <Board />
      <div className="card">
        <div className="card-header d-flex flex-wrap gap-2 align-items-center">
          <ul className="nav nav-tabs card-header-tabs flex-fill" role="tablist">
            {groups.map(([g, items]) => (
              <li className="nav-item" key={g} role="presentation">
                <button type="button" role="tab" aria-selected={!q && g === active} className={`nav-link ${!q && g === active ? 'active' : ''}`}
                  onClick={() => { setFilter(''); setParams({ g }, { replace: true }); }}>
                  {g} <span className="badge bg-secondary-lt ms-1">{items.length}</span>
                </button>
              </li>
            ))}
          </ul>
          <div className="input-icon filter-box">
            <span className="input-icon-addon"><IconSearch size={16} /></span>
            <input type="search" className="form-control form-control-sm" placeholder="Cerca una funzione" value={filter}
              onChange={(e) => setFilter(e.target.value)} aria-label="Cerca una funzione" />
          </div>
        </div>
        <div className="card-body">
          {q && <div className="text-secondary small mb-2">{shown.length} risultati per «{filter.trim()}»</div>}
          <div className="row row-cards">
            {shown.map((item) => (
              <div className="col-sm-6 col-lg-4" key={item.key}><MenuCard item={item} me={me} /></div>
            ))}
            {shown.length === 0 && <div className="col-12 text-secondary">Nessuna funzione corrisponde alla ricerca.</div>}
          </div>
          <div className="text-secondary small mt-3 d-flex gap-3 flex-wrap">
            <span className="d-inline-flex align-items-center gap-1"><IconSparkles size={14} className="text-purple" /> usa l'intelligenza artificiale</span>
            <span className="d-inline-flex align-items-center gap-1"><IconLock size={14} className="text-yellow" /> riservata, in tutto o in parte, agli amministratori</span>
          </div>
        </div>
      </div>
    </>
  );
}
