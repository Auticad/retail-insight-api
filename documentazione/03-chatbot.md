# 3. Il chatbot

## Sintesi

Il chatbot (l'assistente su dati e documenti e l'agente con memoria) risponde soltanto a domande sui **dati di vendita** e sui **documenti aziendali** indicizzati. Lo garantiscono quattro meccanismi indipendenti: un router che rifiuta il fuori ambito, strumenti con query fisse, un utente di database a sola lettura, e controlli sull'output (numeri e citazioni). La quota giornaliera (20 domande per utente) è un contatore nel database.

## Pipeline di una domanda

```mermaid
flowchart TD
    Q["Domanda dell'utente"] --> V1{"Vuota o più di 500 caratteri?"}
    V1 -->|sì| E400["400 Richiesta non valida"]
    V1 -->|no| V2{"Chiave OpenAI presente?"}
    V2 -->|no| E503["503 Funzione AI non attiva"]
    V2 -->|sì| V3{"Conversazione esistente<br/>e dell'utente?"}
    V3 -->|no| E404["404 Non trovata"]
    V3 -->|sì| V4{"Quota: INSERT ... ON CONFLICT<br/>... WHERE used < limite"}
    V4 -->|esaurita| E429["429 Limite giornaliero raggiunto"]
    V4 -->|ok| R["QuestionRouter<br/>output strutturato: DATA, POLICY, BOTH, OUT_OF_SCOPE"]
    R -->|OUT_OF_SCOPE| REF["Rifiuto fisso<br/>nessuno strumento, nessun'altra chiamata"]
    R -->|DATA, POLICY, BOTH| T["Modello + strumenti della rotta<br/>(creati per questa richiesta)"]
    T --> G["Controlli: numeri e citazioni"]
    G -->|"cifra non presente negli strumenti"| W["Una riscrittura, poi avviso all'utente"]
    G -->|ok| S["MarkdownSanitizer"]
    W --> S
    S --> A["Risposta + rotta + fonti + domande rimaste"]
    T -.->|"errore del provider"| RF["Rimborso della domanda + 503"]
```

## Strumenti (nessuno accetta SQL)

| Strumento | Rotta | Che cosa fa | Sorgente |
|---|---|---|---|
| `list_stores` | DATA | elenco negozi (codice, città) | `agent_ro` |
| `monthly_revenue` | DATA | fatturato di un negozio in un mese, con variazione | `agent_ro` |
| `month_over_month` | DATA | fatturato di tutti i negozi in un mese, con posizione | `agent_ro` |
| `revenue_by_store_and_month` | DATA | serie mensile per negozio | `agent_ro` |
| `top_products_by_margin` | DATA | prodotti con più margine in un periodo | `agent_ro` |
| `margin_by_category` | DATA | margine per categoria in un periodo | `agent_ro` |
| `search_company_docs` | POLICY | ricerca vettoriale nei documenti (top 4, soglia di somiglianza) | `agent_ro` su `doc_chunks` |
| `remember` / `recall` | solo agente (19) | preferenze dell'utente, con scadenza | proprietario, solo per l'utente corrente |

Gli strumenti sono oggetti creati **a ogni richiesta**, con l'utente e le prove (`Evidence`) di quella richiesta: non c'è stato condiviso tra utenti.

## Controlli sull'output

```mermaid
flowchart LR
    ANS["Risposta del modello"] --> N["NumberGuard<br/>ogni cifra deve comparire<br/>nei risultati degli strumenti"]
    ANS --> C["Citazioni [file.md]<br/>ammesse solo se il file è stato letto"]
    N -->|"cifra estranea"| RW["Riscrittura (una sola)"]
    RW --> N2{"ancora estranea?"}
    N2 -->|sì| AV["Risposta tenuta con avviso: cifre non verificate"]
    N2 -->|no| OK["Accettata"]
    N -->|ok| OK
    C -->|"citazione non letta"| RM["Citazione tolta + avviso"]
```

Regole di `NumberGuard`: gli interi da 0 a 10 e gli anni sono ammessi; le percentuali sono ammesse solo se restituite da uno strumento; le cifre si confrontano dopo normalizzazione dei separatori italiani, con tolleranza sugli arrotondamenti mostrati (78.659,48 accetta «78.659», «78.659,5» e «78.659,48», non «78.900»). Una risposta DATA **senza alcuna chiamata a strumenti** viene scartata (il modello avrebbe risposto a memoria).

## Memoria delle conversazioni

| Chatbot | Memoria breve | Memoria lunga |
|---|---|---|
| Assistente | ultimi 6 turni, ricomposti a mano a ogni domanda | nessuna |
| Agente | `MessageChatMemoryAdvisor` su `spring_ai_chat_memory`; dopo la risposta verificata la memoria viene riscritta con quella versione | `remember` / `recall` su `agent_memory`, per utente, cancellabile da `DELETE /api/chat/memory/{key}` |

La memoria è scritta **dopo** i controlli: un numero scartato non entra mai nella cronologia da cui il modello ripartirebbe.

## Dati e documenti

```mermaid
flowchart LR
    MD["knowledge/company/*.md<br/>8 file"] --> CH["Chunker<br/>tagli su righe e frasi, titoli come intestazione,<br/>sovrapposizione tra frammenti"]
    CH --> SC["ChunkScreen<br/>scarta testi che sembrano istruzioni"]
    SC --> EM["Embedding OpenAI<br/>1536 dimensioni"]
    EM --> DB[("doc_chunks<br/>pgvector, HNSW coseno")]
    Q["domanda"] --> QE["embedding della domanda"] --> DB
    DB -->|"top 4 con somiglianza ≥ min-score"| DT["DocTools"]
```

L'indicizzazione (funzione «Indicizza i documenti», solo amministratori) è idempotente: rilanciarla non duplica i frammenti. Con l'indice vuoto lo strumento risponde «indicizza i documenti» invece di fingere di non trovare nulla.

## Audio e Markdown

- Le risposte sono Markdown (tabelle, elenchi, grassetto) mostrato da `react-markdown`; immagini, link e HTML sono rimossi sia dal server sia dal client.
- **Lettura ad alta voce**: `speechSynthesis` del browser, attivabile con l'interruttore «Leggi le risposte» o dal tasto «Ascolta» di ogni risposta; il testo letto è il Markdown convertito in frasi, senza simboli di formattazione.
- **Dettatura**: `SpeechRecognition` in italiano. In Chrome e Edge l'audio viene elaborato dai server del browser; l'interfaccia lo dichiara sotto il campo di testo.

## Limiti dichiarati

- Il router è un modello: può classificare male. Il confine che non dipende dal modello sono i permessi di `agent_ro`.
- Il confronto dei numeri non capisce il significato: una cifra giusta attribuita al negozio sbagliato passa. Per questo le risposte mostrano la tabella restituita dallo strumento.
- La soglia `RAG_MIN_SCORE` (0,30) è un valore di partenza non calibrato su OpenAI reale: vedi [documentazione/07](07-test-e-valutazione.md).
