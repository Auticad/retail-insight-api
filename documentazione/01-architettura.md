# 1. Architettura

## Sintesi

Un'applicazione Spring Boot unica serve sia le API REST sia l'interfaccia React compilata (file statici). Il database PostgreSQL contiene i dati di vendita, gli utenti, le quote, la memoria delle conversazioni e i frammenti vettoriali dei documenti. I servizi AI parlano con OpenAI solo attraverso un punto d'accesso (`ModelGateway`), e gli strumenti che il modello può chiamare leggono il database con un utente a sola lettura.

## Componenti

```mermaid
flowchart TB
    subgraph FE["Interfaccia (frontend/)"]
        direction LR
        LOGIN["Login"]
        HOME["Home: schede per gruppo,<br/>bacheca, ricerca"]
        ITEM["Pagina di una funzione<br/>moduli generati da /api/menu"]
        CHAT["Chat: Markdown, voce, quota"]
    end

    subgraph BE["Applicazione (src/main/java)"]
        direction TB
        SEC["security<br/>SecurityConfig · UserBootstrap · LoginAttemptService"]
        WEB["web<br/>controller REST · ApiExceptionHandler"]
        AIP["ai<br/>ChatService · QuestionRouter · SalesTools · DocTools<br/>BriefingService · OutlierService · DocSearchService · NoticeDraftService<br/>UsageLimiter · NumberGuard · MarkdownSanitizer · ModelGateway"]
        DAT["data<br/>SalesStore · SalesRepository · AnalyticsRepository"]
        DOMN["domain<br/>prodotti · KPI · promozioni · meteo<br/>calcolatrice · riordino · anomalie · LFL"]
        ACT["activity · board<br/>registro attività · bacheca"]
        RAG["rag<br/>Chunker · DocIndexer"]
    end

    subgraph DB["PostgreSQL 16 + pgvector"]
        direction LR
        T1[("sales · stores · products<br/>categories")]
        T2[("app_user · usage_counter<br/>chat_conversation · agent_memory<br/>board_notice · activity_log")]
        T3[("doc_chunks (vector 1536)")]
        V1[/"v_sales_enriched"/]
    end

    OAI["OpenAI API"]

    FE -->|"fetch /api, cookie + X-XSRF-TOKEN"| SEC --> WEB
    WEB --> DAT --> T1
    WEB --> DOMN
    WEB --> ACT --> T2
    WEB --> AIP
    AIP --> RAG --> T3
    AIP -->|"utente agent_ro"| V1
    AIP -->|"utente agent_ro"| T3
    AIP --> T2
    AIP --> OAI
    SEC --> T2
```

## Due connessioni al database, due livelli di fiducia

| Connessione | Utente | Che cosa può fare | Chi la usa |
|---|---|---|---|
| Proprietario | `DB_USER` | creare lo schema (Flyway), leggere e scrivere tutte le tabelle | controller, report, utenti, quote, indicizzazione |
| Sola lettura | `agent_ro` | `SELECT` su `v_sales_enriched` e `doc_chunks`, transazioni `readOnly` | solo gli strumenti del chatbot |

Per questo nel codice esistono due `DataSource`, due `JdbcClient` (`ownerJdbc` è `@Primary`, l'altro ha qualificatore `readOnly`), due `AnalyticsRepository` e due `VectorStore` (`docVectorStore` e `readOnlyVectorStore`). Il punto è che lo strumento del chatbot **non può** ricevere per sbaglio la connessione che scrive.

## Flusso di una richiesta (funzioni non AI)

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Spring Security
    participant C as Controller
    participant D as Repository
    participant P as PostgreSQL
    B->>S: GET /api/reports/by-store?from=...&to=... (cookie RETAIL_SESSION)
    S->>S: sessione valida? ruolo sufficiente?
    S->>C: richiesta autenticata
    C->>C: validazione dei parametri (400 se non validi)
    C->>D: report per negozio
    D->>P: SELECT parametrizzata
    P-->>D: righe
    D-->>C: oggetti di dominio
    C-->>B: ResultView (tabella in JSON)
```

Tutte le funzioni restituiscono lo stesso formato (`ResultView`: tabella, coppie etichetta/valore o testo), così l'interfaccia ha **un solo** componente per mostrare i risultati.

## Interfaccia

- **Vite + React 19**, componenti **Tabler** (`@tabler/core`, `@tabler/icons-react`), `react-router-dom` con `HashRouter` (nessuna configurazione del server per i percorsi).
- `GET /api/menu` descrive le 29 funzioni come dati (nome breve `key`, titolo, gruppo, se usa l'AI, parametri, azioni, se riservata); la pagina `ItemPage` costruisce il modulo da quella descrizione e la home (`Home`) ne ricava le schede, raggruppate e filtrabili. Il numero di ogni funzione resta nei dati (`id`, usato da test e documentazione) ma non è mostrato: l'indirizzo di una funzione è `#/voce/<key>`, per esempio `#/voce/anomalie`. Un'icona a scintille segna le funzioni AI, un lucchetto quelle riservate, entrambe con descrizione al passaggio e `aria-label`.
- Il Markdown delle risposte è mostrato con `react-markdown` + `remark-gfm`, **senza HTML** e con i link disattivati: seconda difesa, indipendente da `MarkdownSanitizer` lato server.
- Audio: `SpeechRecognition` (dettatura, `it-IT`) e `speechSynthesis` (lettura) del browser.

## Moduli del codice

| Pacchetto | Responsabilità |
|---|---|
| `web` | controller REST, formato comune `ResultView`, `ApiExceptionHandler` (mappa errori su 400/403/404/429/503, mai stack trace) |
| `ai` | tutto ciò che parla con il modello: router, strumenti, quote, controlli sull'output |
| `security` | catena di filtri, utenti da database, blocco dopo i tentativi |
| `data` | `SalesStore` sceglie la sorgente (CSV o database); repository con SQL parametrizzato |
| `domain` | logica del corso: prodotti, KPI, sconti, promozioni, meteo (riusata dall'agente a riga di comando); dalla 1.1 anche `CommercialCalculator`, `ReorderPlanner`, `RevenueOutliers`, `LikeForLike`, tutte funzioni pure e testate senza database |
| `activity`, `board` | registro delle attività (90 giorni) e bacheca degli avvisi, su tabelle non leggibili dal chatbot |
| `rag` | divisione dei documenti in frammenti, filtro dei contenuti, indicizzazione idempotente |
| `config` | `DataSource`, `VectorStore`, proprietà tipizzate (`AppProperties`) |
