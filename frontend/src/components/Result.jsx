import { IconInfoCircle } from '@tabler/icons-react';
import Markdown from './Markdown.jsx';
import { fmt, isNumeric } from '../format.js';

export default function Result({ result }) {
  if (!result) return null;
  return (
    <div className="card mt-3">
      <div className="card-header">
        <h3 className="card-title">{result.title}</h3>
      </div>
      {result.type === 'table' && (
        <div className="table-responsive">
          <table className="table table-vcenter card-table result-table">
            <thead>
              <tr>
                {result.columns.map((c) => (
                  <th key={c.key} className={isNumeric(c.format) ? 'num' : ''}>{c.label}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {result.rows.length === 0 && (
                <tr><td colSpan={result.columns.length} className="text-secondary">Nessun dato nel periodo scelto.</td></tr>
              )}
              {result.rows.map((row, i) => (
                <tr key={i}>
                  {result.columns.map((c) => (
                    <td key={c.key} className={isNumeric(c.format) ? 'num' : ''}>{fmt(row[c.key], c.format)}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {result.type === 'pairs' && (
        <div className="card-body">
          <dl className="row mb-0">
            {result.rows.map((r, i) => (
              <div className="row mb-1" key={i}>
                <dt className="col-sm-5 text-secondary fw-normal">{r.label}</dt>
                <dd className="col-sm-7 mb-0 fw-medium">{fmt(r.value, r.format)}</dd>
              </div>
            ))}
          </dl>
        </div>
      )}
      {result.type === 'markdown' && (
        <div className="card-body"><Markdown text={result.markdown || ''} /></div>
      )}
      {result.notes?.length > 0 && (
        <div className="card-footer">
          {result.notes.map((n, i) => (
            <div key={i} className="text-secondary small d-flex gap-2">
              <IconInfoCircle size={16} className="mt-1 flex-shrink-0" /> <span>{n}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
