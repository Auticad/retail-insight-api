const eur = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' });
const int = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 0 });
const num = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 2 });
const pct = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 2, maximumFractionDigits: 2, signDisplay: 'exceptZero' });

export function fmt(value, format) {
  if (value === null || value === undefined || value === '') return '–';
  const n = Number(value);
  switch (format) {
    case 'eur': return Number.isFinite(n) ? eur.format(n) : String(value);
    case 'pct': return Number.isFinite(n) ? `${pct.format(n)} %` : String(value);
    case 'int': return Number.isFinite(n) ? int.format(n) : String(value);
    case 'num': return Number.isFinite(n) ? num.format(n) : String(value);
    default: return String(value);
  }
}

export const isNumeric = (format) => ['eur', 'pct', 'int', 'num'].includes(format);

/** Il Markdown della risposta ridotto a testo da leggere ad alta voce: niente simboli, tabelle lette riga per riga. */
export function toSpeech(markdown) {
  return markdown
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/`([^`]*)`/g, '$1')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, '')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/\[[\w.-]+\.md\]/g, '')
    .replace(/^\s*\|?\s*:?-{2,}.*$/gm, '')
    .replace(/\|/g, ', ')
    .replace(/^\s{0,3}#{1,6}\s*/gm, '')
    .replace(/^\s*[-*+]\s+/gm, '')
    .replace(/^\s*\d+[.)]\s+/gm, '')
    .replace(/[*_~>]/g, '')
    .replace(/\s+\n/g, '\n')
    .replace(/\n{2,}/g, '. ')
    .replace(/\s{2,}/g, ' ')
    .trim();
}
