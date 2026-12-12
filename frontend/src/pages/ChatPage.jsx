import { useCallback, useEffect, useRef, useState } from 'react';
import { IconMicrophone, IconPlayerStop, IconRefresh, IconSend, IconTrash, IconVolume } from '@tabler/icons-react';
import { api } from '../api.js';
import Markdown from '../components/Markdown.jsx';
import { toSpeech } from '../format.js';
import { canListen, canSpeak, speak, startListening, stopSpeaking } from '../voice.js';

const MAX = 500;
const EXAMPLES = {
  assistant: [
    'Quanto ha fatturato ogni negozio a novembre?',
    'Posso rendere un capo pagato con lo sconto del 40%?',
    'Seregno ha perso fatturato a novembre: posso fare sconti del 25% per recuperare?',
  ],
  agent: [
    'Qual è la classifica dei negozi per fatturato a ottobre?',
    'Quali categorie hanno il margine più alto a novembre?',
    'Ricorda che preferisco i report con le cifre in euro e senza decimali.',
  ],
};

export default function ChatPage({ mode }) {
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [conversationId, setConversationId] = useState(null);
  const [remaining, setRemaining] = useState(null);
  const [limit, setLimit] = useState(20);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [listening, setListening] = useState(false);
  const [speakingIdx, setSpeakingIdx] = useState(-1);
  const [autoRead, setAutoRead] = useState(false);
  const [memory, setMemory] = useState([]);
  const recRef = useRef(null);
  const endRef = useRef(null);

  const loadMemory = useCallback(async () => {
    if (mode !== 'agent') return;
    try { setMemory(await api('GET', '/api/chat/memory')); } catch { /* non essenziale */ }
  }, [mode]);

  useEffect(() => {
    api('GET', '/api/chat/quota').then((q) => setRemaining(q.remaining)).catch(() => {});
    loadMemory();
    return () => { stopSpeaking(); recRef.current?.abort?.(); };
  }, [loadMemory]);
  useEffect(() => { endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' }); }, [messages, busy]);

  const read = (idx, text) => {
    setSpeakingIdx(idx);
    speak(toSpeech(text), { onEnd: () => setSpeakingIdx(-1) });
  };

  const send = async (text) => {
    const question = text.trim();
    if (!question || busy) return;
    setError('');
    setBusy(true);
    setInput('');
    setMessages((m) => [...m, { role: 'user', text: question }]);
    try {
      const r = await api('POST', `/api/chat/${mode}`, { body: { question, conversationId } });
      setConversationId(r.conversationId);
      setRemaining(r.remaining);
      setLimit(r.limit);
      setMessages((m) => {
        const next = [...m, { role: 'bot', text: r.answer, route: r.route, sources: r.sources, warnings: r.warnings }];
        if (autoRead) setTimeout(() => read(next.length - 1, r.answer), 0);
        return next;
      });
      loadMemory();
    } catch (err) {
      if (err.status === 429) setRemaining(0);
      setError(err.message || 'Richiesta non riuscita.');
      setMessages((m) => m.slice(0, -1));
      setInput(question);
    } finally {
      setBusy(false);
    }
  };

  const toggleMic = () => {
    if (listening) { recRef.current?.stop(); return; }
    stopSpeaking();
    setError('');
    recRef.current = startListening({
      onText: (t) => setInput(t.slice(0, MAX)),
      onEnd: () => setListening(false),
      onError: (e) => { setListening(false); setError(e === 'not-allowed' ? 'Il microfono è bloccato: consentilo dalle impostazioni del sito.' : `Dettatura non riuscita (${e}).`); },
    });
    setListening(Boolean(recRef.current));
  };

  const newChat = () => { stopSpeaking(); setMessages([]); setConversationId(null); setError(''); };
  const forget = async (key) => { await api('DELETE', `/api/chat/memory/${encodeURIComponent(key)}`); loadMemory(); };
  const exhausted = remaining === 0;

  return (
    <div className="row row-cards">
      <div className={mode === 'agent' ? 'col-lg-8' : 'col-12'}>
        <div className="card">
          <div className="card-header">
            <h3 className="card-title">{mode === 'agent' ? 'Agente conversazionale' : 'Assistente su dati e documenti'}</h3>
            <div className="card-actions d-flex align-items-center gap-2">
              <span className={`badge ${exhausted ? 'bg-red-lt' : 'bg-green-lt'}`} title="Domande rimaste oggi">
                Restano {remaining === null ? '…' : remaining} domande su {limit}
              </span>
              <label className="form-check form-switch m-0" title={canSpeak ? '' : 'Il tuo browser non supporta la lettura ad alta voce'}>
                <input className="form-check-input" type="checkbox" checked={autoRead} disabled={!canSpeak}
                       onChange={(e) => { setAutoRead(e.target.checked); if (!e.target.checked) stopSpeaking(); }} />
                <span className="form-check-label">Leggi le risposte</span>
              </label>
              <button className="btn btn-sm btn-outline-secondary" onClick={newChat}><IconRefresh size={16} className="me-1" />Nuova</button>
            </div>
          </div>
          <div className="card-body chat-box">
            {messages.length === 0 && (
              <div className="text-secondary">
                <p>Chiedi dei dati di vendita (cifre, classifiche, confronti) o delle regole aziendali (resi, sconti, orari, inventario…).
                  Le domande su altri argomenti vengono rifiutate.</p>
                <div className="d-flex flex-column gap-2 align-items-start">
                  {EXAMPLES[mode].map((q) => (
                    <button key={q} className="btn btn-sm btn-outline-primary text-start" onClick={() => send(q)} disabled={busy || exhausted}>{q}</button>
                  ))}
                </div>
              </div>
            )}
            <div className="d-flex flex-column gap-3">
              {messages.map((m, i) => m.role === 'user' ? (
                <div key={i} className="bubble user">{m.text}</div>
              ) : (
                <div key={i} className="bubble bot">
                  <Markdown text={m.text} />
                  {m.warnings?.length > 0 && (
                    <div className="alert alert-warning py-2 mt-2 mb-0 small">{m.warnings.map((w, k) => <div key={k}>{w}</div>)}</div>
                  )}
                  <div className="d-flex align-items-center gap-2 mt-2 flex-wrap">
                    {m.route && <span className="badge bg-azure-lt">{m.route}</span>}
                    {m.sources?.map((s) => <span key={s} className="badge bg-yellow-lt">{s}</span>)}
                    {canSpeak && (speakingIdx === i
                      ? <button className="btn btn-sm btn-ghost-danger ms-auto" onClick={() => { stopSpeaking(); setSpeakingIdx(-1); }}><IconPlayerStop size={16} /> Ferma</button>
                      : <button className="btn btn-sm btn-ghost-secondary ms-auto" onClick={() => read(i, m.text)}><IconVolume size={16} /> Ascolta</button>)}
                  </div>
                </div>
              ))}
              {busy && <div className="bubble bot text-secondary"><span className="spinner-border spinner-border-sm me-2" />Sto consultando i dati…</div>}
              <div ref={endRef} />
            </div>
          </div>
          <div className="card-footer">
            {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
            {exhausted && <div className="alert alert-warning py-2">Hai usato tutte le domande di oggi. È un esercizio didattico: il contatore riparte domani.</div>}
            <form onSubmit={(e) => { e.preventDefault(); send(input); }}>
              <div className="input-group">
                {canListen && (
                  <button type="button" className={`btn ${listening ? 'btn-danger mic-on' : 'btn-outline-secondary'}`} onClick={toggleMic}
                          title={listening ? 'Ferma la dettatura' : 'Detta la domanda'} aria-label="Microfono" disabled={busy || exhausted}>
                    <IconMicrophone size={18} />
                  </button>
                )}
                <textarea className="form-control" rows={2} maxLength={MAX} value={input} placeholder="Scrivi o detta una domanda…"
                          disabled={busy || exhausted} onChange={(e) => setInput(e.target.value)}
                          onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(input); } }} />
                <button className="btn btn-primary" type="submit" disabled={busy || exhausted || !input.trim()}><IconSend size={18} className="me-1" />Invia</button>
              </div>
              <div className="d-flex justify-content-between text-secondary small mt-1">
                <span>{canListen ? 'Dettatura in italiano. In Chrome l’audio passa dai server del browser.' : 'Dettatura non disponibile in questo browser.'}</span>
                <span>{input.length}/{MAX}</span>
              </div>
            </form>
          </div>
        </div>
      </div>
      {mode === 'agent' && (
        <div className="col-lg-4">
          <div className="card">
            <div className="card-header"><h3 className="card-title">Preferenze ricordate</h3></div>
            <div className="card-body">
              {memory.length === 0 && <div className="text-secondary small">Niente di memorizzato. Prova: «Ricorda che preferisco…».</div>}
              {memory.map((m) => (
                <div key={m.key} className="d-flex align-items-start gap-2 mb-2">
                  <div className="flex-fill"><div className="fw-medium">{m.key}</div><div className="text-secondary small">{m.value}</div></div>
                  <button className="btn btn-sm btn-ghost-danger" title="Dimentica" onClick={() => forget(m.key)}><IconTrash size={16} /></button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
