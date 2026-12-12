import { Link } from 'react-router-dom';
import {
  IconBook2, IconBrain, IconBuildingWarehouse, IconCalculator, IconCategory, IconChartBar, IconCloudRain, IconCoin,
  IconDatabase, IconDatabaseImport, IconDownload, IconFileAnalytics, IconFileText, IconListDetails, IconLock, IconMessageChatbot,
  IconMessages, IconPackage, IconPercentage, IconReportAnalytics, IconSparkles, IconStar, IconTags, IconTrophy,
} from '@tabler/icons-react';

const ICONS = {
  1: IconListDetails, 2: IconCalculator, 3: IconPercentage, 4: IconChartBar, 5: IconBuildingWarehouse, 6: IconTrophy, 7: IconCategory,
  8: IconReportAnalytics, 9: IconTags, 10: IconCoin, 11: IconDownload, 12: IconCloudRain, 13: IconDatabase, 14: IconDatabaseImport,
  15: IconFileAnalytics, 16: IconSparkles, 17: IconStar, 18: IconFileText, 19: IconMessageChatbot, 20: IconBook2, 21: IconMessages,
};
const GROUP_ORDER = ['Prodotti', 'Report', 'Dati', 'Operazioni', 'Intelligenza artificiale'];

export default function Home({ menu, me }) {
  if (!menu) return <div className="text-center py-5"><div className="spinner-border" /></div>;
  const groups = GROUP_ORDER.map((g) => [g, menu.items.filter((i) => i.group === g)]).filter(([, items]) => items.length);
  return (
    <>
      <div className="page-header mb-3">
        <h2 className="page-title">Le 21 funzioni</h2>
        <div className="text-secondary">
          Dati di vendita dal {menu.periodFrom} al {menu.periodTo} · sorgente in uso: <span className="badge bg-azure-lt">{menu.source}</span>
        </div>
      </div>
      {groups.map(([group, items]) => (
        <section key={group} className="mb-4">
          <h3 className="subheader mb-2 d-flex align-items-center gap-2">
            {group === 'Intelligenza artificiale' && <IconBrain size={16} />} {group}
          </h3>
          <div className="row row-cards">
            {items.map((item) => {
              const Icon = ICONS[item.id] || IconPackage;
              const locked = !me.admin && item.actions.length > 0 && item.actions.every((a) => a.adminOnly);
              return (
                <div className="col-sm-6 col-lg-4 col-xl-3" key={item.id}>
                  <Link to={`/voce/${item.id}`} className="card card-link menu-card text-decoration-none" aria-label={`Voce ${item.id}: ${item.title}`}>
                    <div className="card-body">
                      <div className="d-flex align-items-center gap-3 mb-2">
                        <span className="avatar bg-primary-lt"><Icon size={22} /></span>
                        <div>
                          <div className="text-secondary small num">Voce {item.id}</div>
                          <div className="fw-bold">{item.title}</div>
                        </div>
                      </div>
                      <div className="text-secondary small">{item.summary}</div>
                      <div className="mt-2 d-flex gap-1 flex-wrap">
                        {item.ai && <span className="badge bg-purple-lt">AI · OpenAI</span>}
                        {item.actions.some((a) => a.adminOnly) && (
                          <span className={`badge ${locked ? 'bg-red-lt' : 'bg-yellow-lt'}`}>
                            <IconLock size={12} className="me-1" />{locked ? 'solo amministratori' : 'parte riservata'}
                          </span>
                        )}
                      </div>
                    </div>
                  </Link>
                </div>
              );
            })}
          </div>
        </section>
      ))}
    </>
  );
}
