# 8. Decisioni e limiti

## Sintesi

Le scelte seguono un criterio: ciò che dev'essere garantito lo garantisce il codice o il database, non il modello. Dove una scelta ha un costo, è scritto qui.

## Decisioni

| # | Decisione | Alternativa scartata | Motivo | Costo |
|---|---|---|---|---|
| 1 | Strumenti con query fisse per il chatbot | Text-to-SQL scritto dal modello | un'interrogazione generata non si può dimostrare sicura; con query fisse l'insieme delle risposte possibili è finito e testabile | il chatbot sa rispondere solo a ciò che gli strumenti coprono |
| 2 | Utente `agent_ro` con `SELECT` su due relazioni | un solo utente con controlli nel codice | un errore di programmazione non può allargare i permessi | due `DataSource` da gestire |
| 3 | Router strutturato prima degli strumenti | un unico prompt «rispondi solo su…» | il rifiuto costa una sola chiamata e non espone gli strumenti | un modello può classificare male |
| 4 | Controllo dei numeri sull'output | fidarsi del testo | le cifre sbagliate sono il difetto più dannoso in un report | non coglie cifre giuste attribuite alla cosa sbagliata |
| 5 | Quota nel database | contatore in memoria | sopravvive ai riavvii, vale su più istanze, l'incremento è atomico | una scrittura in più per domanda |
| 6 | Sessione con cookie `HttpOnly` + CSRF | JWT nel `localStorage` | il token non è leggibile da JavaScript, quindi non rubabile con XSS; l'applicazione è una sola, non serve un token portabile | stato di sessione sul server |
| 7 | Web Speech API del browser | servizio vocale di OpenAI | nessun costo, nessuna chiave, nessun audio che passa dal nostro server | qualità e disponibilità dipendono dal browser; in Chrome l'audio va ai server del browser |
| 8 | OpenAI per chat ed embedding | Ollama locale | richiesta dell'esercizio; un unico fornitore semplifica la configurazione | costo per token, dati inviati a un servizio esterno |
| 9 | Nessuna temperatura impostata | `temperature` fissa | i modelli gpt-5 non la accettano (documentazione Spring AI) | meno controllo sulla variabilità |
| 9b | `reasoning-effort: none` | lasciare il predefinito del modello (`medium`) | con gpt-6-luna (e i modelli GPT-5.4+) Chat Completions accetta le funzioni `@Tool` solo con `none`, altrimenti 400 e quindi 503 nell'assistente e nell'agente (documentazione OpenAI del modello); il difetto è emerso al primo uso con la chiave reale | niente ragionamento esteso: risposte più rapide ed economiche, ma meno profonde; per ragionare di più servirebbe l'API Responses (`OpenAiResponsesChatModel`), non provata qui |
| 10 | `docs/` riservata a GitHub Pages; documenti aziendali in `knowledge/` | tutto in `docs/` | Pages pubblica `docs/`: i documenti da indicizzare non devono finire sul sito | — |
| 11 | Catalogo e scorte in memoria | tabelle di inventario | è la logica del corso, riusata dall'agente a riga di comando | si azzerano al riavvio |
| 12 | Menu come dati, con nome breve (`key`) e senza numeri visibili | una pagina React per funzione; numeri nel titolo | aggiungere una funzione è una riga nel server; il numero serviva solo per «chiamare» la funzione, ora basta il nome | `id` e `key` da tenere coerenti (lo verifica `DocsAndApiIT`) |
| 13 | Anomalie con baseline locale: stesso giorno della settimana, stesso negozio, ±8 settimane, mediana e MAD | media e deviazione standard su tutto il periodo | nel commercio un sabato si confronta con i sabati; mediana e MAD non sono trascinate dai valori anomali | servono almeno 6 giorni omologhi; con pochi campioni la soglia segnala più del dovuto (circa il 3,5% su 90 giorni) |
| 14 | Confronto LFL a 364 giorni, negozio comparabile se ha venduto in almeno il 90% dei giorni di entrambi i periodi | stesso intervallo di date dell'anno prima | 364 giorni sono 52 settimane: stessi giorni della settimana; i negozi chiusi o aperti a metà periodo non falsano il totale | la soglia del 90% è una scelta, non una norma contabile |
| 15 | Briefing e bozza di avviso: il modello scrive, il codice calcola e verifica | far calcolare le cifre al modello | ogni numero del testo deve comparire nei dati passati; una riscrittura, poi avviso (stesso schema del chatbot) | non coglie cifre giuste attribuite alla cosa sbagliata |
| 16 | Bacheca e registro su tabelle senza `GRANT` ad `agent_ro` | un filtro nel codice | il chatbot non può leggerle nemmeno per errore | due tabelle da gestire in più |

## Limiti noti

1. **Verifica con OpenAI reale parziale.** Le funzioni AI della versione 1.0.1 sono state provate dall'autore con il servizio reale (modello, `OPENAI_BASE_URL` e formati hanno funzionato dopo la correzione di `reasoning-effort`). Non sono state provate le quattro funzioni AI della 1.1, non c'è una valutazione sistematica della qualità e `RAG_MIN_SCORE` non è tarata ([procedura](07-test-e-valutazione.md)).
2. **Docker e Compose non sono stati eseguiti** nell'ambiente in cui il progetto è stato scritto: `Dockerfile`, `docker-compose.yml` e il workflow CI sono scritti ma non provati. L'applicazione e il database (PostgreSQL 16 con pgvector) sono invece stati eseguiti senza Docker.
3. **Il filtro del fuori ambito è probabilistico.** Le garanzie rigide sono: nessuno strumento di rete, nessun SQL libero, permessi del database.
4. **Un solo nodo.** Il blocco dopo i tentativi e le quote sono nel database e reggono più istanze; le sessioni no (sono in memoria): per più istanze servirebbe Spring Session.
5. **Dati di prova.** Le vendite coprono tre anni: gli ultimi tre mesi sono quelli originali del corso, il resto è generato in modo pseudo-casuale (`tools/generate_sales.py`). Recensioni e documenti aziendali sono di fantasia. Confronto LFL e anomalie mostrano il metodo, non il comportamento di una catena vera.
   - Le anomalie sono un segnale da verificare (chiusure, errori di cassa, promozioni), non una diagnosi; il commento AI non propone cause.
   - Il registro attività conserva 90 giorni e non contiene testo delle domande al chatbot né password.
6. **Accessibilità e telefono.** L'interfaccia è responsive (Tabler) ma non è stata verificata con uno screen reader.

## Possibili sviluppi (SMART)

| Obiettivo | Misura di riuscita | Scadenza indicativa |
|---|---|---|
| Valutare il chatbot con il modello reale | 20 domande, ≥ 90% corrette secondo i criteri di [documentazione/07](07-test-e-valutazione.md) | con la chiave reale (non ancora eseguita) |
| Aggiungere uno strumento per la ricerca prodotto | 3 nuove domande coperte, test `ChatServiceIT` aggiunto | 1 settimana |
| Spring Session su PostgreSQL | due istanze dietro lo stesso proxy mantengono la sessione | 1 settimana |
| Streaming delle risposte | primo carattere visibile in meno di 2 secondi | 2 settimane |
