# Retail Insight API

Applicazione web didattica su vendite di una catena di negozi: **21 funzioni** scelte da un'interfaccia React (Tabler), accesso protetto da Spring Security, e un **chatbot che risponde solo sul contenuto del database** (dati di vendita e documenti aziendali), con risposte in Markdown, lettura vocale e un massimo di 20 domande al giorno per utente.

[![CI](https://github.com/Auticad/retail-insight-api/actions/workflows/ci.yml/badge.svg)](https://github.com/Auticad/retail-insight-api/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-blue)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen)
![Spring AI 2.0](https://img.shields.io/badge/Spring%20AI-2.0-brightgreen)
![PostgreSQL 16 + pgvector](https://img.shields.io/badge/PostgreSQL%2016-pgvector-336791)
![Licenza MIT](https://img.shields.io/badge/licenza-MIT-lightgrey)

> Esercizio del corso Java + AI (docente M. Mincone). Non è un prodotto: i dati sono di prova e i limiti sono scelti per tenere sotto controllo il costo di un esercizio.

## In breve

| | |
|---|---|
| **Che cosa fa** | Catalogo, KPI, sconti, promozioni, report per negozio / prodotto / categoria, export CSV, vendita al banco, analisi dal database; commenti, classificazioni e report generati con Spring AI e OpenAI; chatbot su dati e documenti aziendali |
| **Come è fatto** | Spring Boot 4.1 · Spring AI 2.0 · PostgreSQL 16 con pgvector · Flyway · React 19 + Tabler · Docker Compose |
| **Dove la sicurezza conta** | Login con sessione e CSRF, password con BCrypt, blocco dopo 5 tentativi, utente del database a sola lettura per il chatbot, nessuna chiamata verso l'esterno dagli strumenti del chatbot |
| **Stato della verifica** | 136 test unitari e 31 di integrazione su PostgreSQL reale; prova end-to-end con un server OpenAI simulato. **Mai provato con la chiave OpenAI reale**: vedi [Limiti noti](#limiti-noti) |

## Screenshot

> Gli screenshot sono stati generati con il **server OpenAI di prova** incluso nel repository (`tools/mock-openai`), non con un modello reale: le risposte del chatbot e dei report AI mostrano la struttura, non la qualità di un modello.

| Accesso | Le 21 funzioni |
|---|---|
| ![Pagina di accesso](docs/assets/screenshots/01-login.png) | ![Home con le 21 funzioni](docs/assets/screenshots/02-home.png) |

| Classifica prodotti | Fatturato per negozio |
|---|---|
| ![Classifica prodotti](docs/assets/screenshots/03-classifica.png) | ![Fatturato per negozio](docs/assets/screenshots/04-negozi.png) |

| Chatbot: dati, documenti e rifiuto del fuori ambito | Report mensile generato con l'AI |
|---|---|
| ![Chatbot](docs/assets/screenshots/05-chat.png) | ![Report AI](docs/assets/screenshots/06-report-ai.png) |

| Classificazione delle recensioni | Commento ai KPI |
|---|---|
| ![Recensioni](docs/assets/screenshots/07-recensioni.png) | ![Commento ai KPI](docs/assets/screenshots/09-commento-kpi.png) |

## Le 21 funzioni

Ogni funzione è un tasto nella home; l'elenco con parametri e azioni arriva dal server (`GET /api/menu`), quindi l'interfaccia non ha una pagina scritta a mano per voce.

| Gruppo | Voci | Accesso |
|---|---|---|
| Prodotti | 1 Catalogo · 2 KPI di un prodotto · 3 Sconto su uno scontrino · 9 Simulatore di promozioni | utenti |
| Report | 4 Settimanale · 5 Per negozio · 6 Classifica prodotti · 7 Per categoria · 8 Confronto tra due periodi | utenti |
| Dati | 12 Meteo e vendite · 13 Sorgente dei dati · 14 Importa il CSV · 15 Analisi dal database | 13 (cambio) e 14: **amministratori** |
| Operazioni | 10 Vendita al banco · 11 Esporta in CSV · 20 Indicizza i documenti | 10 e 20: **amministratori** |
| Intelligenza artificiale | 16 Commento ai KPI · 17 Classifica le recensioni · 18 Report mensile · 19 Agente conversazionale · 21 Assistente su dati e documenti | utenti, con quota giornaliera |

Le voci 16–21 usano Spring AI con OpenAI: modello di chat da `OPENAI_CHAT_MODEL`, embedding `text-embedding-3-small` (1536 dimensioni).

## Architettura

```mermaid
flowchart LR
    subgraph Browser
        UI["React + Tabler<br/>Markdown · Web Speech API"]
    end
    subgraph "Spring Boot 4.1"
        SEC["Spring Security<br/>sessione · CSRF · ruoli"]
        API["Controller REST<br/>/api/..."]
        AI["Servizi AI<br/>router · strumenti · controlli"]
        DOM["Dominio e report<br/>(logica del corso)"]
    end
    subgraph "PostgreSQL 16 + pgvector"
        OWN[("Utente proprietario<br/>vendite · utenti · quote")]
        RO[("Utente agent_ro<br/>SOLO v_sales_enriched e doc_chunks")]
    end
    OAI["OpenAI API<br/>chat + embedding"]

    UI -->|"HTTPS / cookie di sessione"| SEC --> API
    API --> DOM --> OWN
    API --> AI
    AI -->|"strumenti con query fisse"| RO
    AI -->|"prompt + risultati degli strumenti"| OAI
    API --> OWN
```

Il dettaglio dei componenti è in [documentazione/01-architettura.md](documentazione/01-architettura.md).

## Il chatbot: che cosa può e non può fare

Il chatbot risponde **solo** a domande sui dati di vendita e sui documenti aziendali indicizzati. Non ha strumenti web, non esegue SQL scritto dal modello, non può leggere utenti, quote o conversazioni di altri.

```mermaid
sequenceDiagram
    actor U as Utente
    participant C as ChatService
    participant L as Quota (DB)
    participant R as Router (modello)
    participant T as Strumenti (agent_ro)
    participant M as Modello di chat
    U->>C: domanda (max 500 caratteri)
    C->>C: lunghezza, chiave, proprietà della conversazione
    C->>L: prenota 1 domanda (max 20 al giorno)
    alt quota esaurita
        L-->>U: 429 «limite giornaliero raggiunto»
    end
    C->>R: classifica la domanda
    alt fuori ambito
        R-->>U: rifiuto, nessun altro costo
    else dati / documenti / entrambi
        C->>M: domanda + strumenti
        M->>T: richieste di strumenti (SELECT parametrizzate)
        T-->>M: risultati
        M-->>C: risposta in Markdown
        C->>C: controllo numeri e citazioni, pulizia Markdown
        C-->>U: risposta + fonti + domande rimaste
    end
```

| Limite | Come è imposto | Dove |
|---|---|---|
| Solo il contenuto del database | strumenti con query fisse; utente `agent_ro` con `SELECT` su due sole relazioni | `SalesTools`, `DocTools`, migrazione `V5` |
| Niente accesso all'esterno | nessuno strumento di rete; CSP `connect-src 'self'`; link, immagini e HTML rimossi dalle risposte | `SecurityConfig`, `MarkdownSanitizer` |
| Massimo 20 domande al giorno | contatore atomico per utente e giorno (fuso Europe/Rome), rimborso se il provider fallisce | `UsageLimiter` |
| Niente numeri inventati | ogni cifra della risposta deve comparire nei risultati degli strumenti; una riscrittura, poi avviso | `NumberGuard`, `Evidence` |
| Rifiuto del fuori ambito | classificazione strutturata prima di qualsiasi strumento | `QuestionRouter` |

La risposta si può **ascoltare** (Web Speech API del browser) e la domanda si può **dettare**: nel browser Chrome la dettatura invia l'audio ai server del browser, non a questa applicazione.

## Avvio rapido

Requisiti: Java 21, Maven 3.9, Node 22, Docker (per PostgreSQL con pgvector).

```bash
git clone https://github.com/Auticad/retail-insight-api.git
cd retail-insight-api
cp .env.example .env          # compila almeno DB_PASSWORD, AGENT_DB_PASSWORD, APP_ADMIN_PASSWORD
```

**A. Tutto in container**

```bash
docker compose up -d --build
# apri http://localhost:8080
```

**B. Sviluppo locale** (database in Docker, applicazione dall'IDE)

```bash
docker compose up -d db
cd frontend && npm ci && npm run build && cd ..
mvn spring-boot:run           # legge le variabili dal file .env
# interfaccia con ricarica a caldo: cd frontend && npm run dev   (proxy verso :8080)
```

**C. Senza chiave OpenAI** (prova della struttura, non della qualità)

```bash
python3 tools/mock-openai/mock_openai.py 8089 &
# nel .env: OPENAI_API_KEY=prova  e  OPENAI_BASE_URL=http://127.0.0.1:8089/v1
```

Al primo avvio con una tabella `sales` vuota l'applicazione importa `data/sales.csv`. Per attivare il chatbot sui documenti, accedi come amministratore e usa la voce **20 · Indicizza i documenti** (8 file in `knowledge/company`, 12 frammenti).

## Configurazione

Tutte le impostazioni sono variabili d'ambiente (o righe del file `.env`, mai pubblicato). L'elenco completo è in [`.env.example`](.env.example).

| Variabile | Significato | Predefinito |
|---|---|---|
| `OPENAI_API_KEY` | chiave OpenAI; senza, le voci 16–21 rispondono 503 e il resto funziona | vuota |
| `OPENAI_BASE_URL` | **deve terminare con `/v1`** | `https://api.openai.com/v1` |
| `OPENAI_CHAT_MODEL` | modello di chat | `gpt-6-luna` |
| `OPENAI_REASONING_EFFORT` | ragionamento del modello; con `gpt-6-luna` le funzioni (voci 19 e 21) in Chat Completions richiedono `none` | `none` |
| `DB_PASSWORD` | password del proprietario del database | obbligatoria |
| `AGENT_DB_PASSWORD` | password dell'utente a sola lettura (senza `'` né `$`) | obbligatoria |
| `APP_ADMIN_PASSWORD` | password dell'amministratore, almeno 12 caratteri | nessun amministratore |
| `CHAT_QUESTIONS_PER_DAY` | domande al giorno per utente | `20` |
| `COOKIE_SECURE` | `true` quando l'applicazione è servita via HTTPS | `false` |

## Sicurezza

- Password salvate solo come hash BCrypt (costo 12); login con messaggio identico per utente ignoto e password errata; blocco dell'account per 15 minuti dopo 5 tentativi.
- Sessione in cookie `HttpOnly` con `SameSite=Lax`; protezione CSRF con token in cookie e header `X-XSRF-TOKEN`; identificativo di sessione rigenerato al login.
- Ruoli `ADMIN` e `USER`: le operazioni che scrivono (vendita al banco, cambio sorgente, importazione, indicizzazione) sono riservate agli amministratori (`@PreAuthorize`).
- Intestazioni: `Content-Security-Policy` (`connect-src 'self'`), `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy` (microfono solo dalla stessa origine), HSTS dietro HTTPS.
- Il chatbot lavora con un utente di database **a sola lettura** su due relazioni: anche un errore di programmazione non gli darebbe accesso a utenti, quote o conversazioni.
- Segreti solo in variabili d'ambiente; `.env` è nel `.gitignore`; l'immagine Docker non contiene segreti.

Dettagli e modello delle minacce: [documentazione/02-sicurezza.md](documentazione/02-sicurezza.md).

## Test

```bash
mvn test                                                         # 136 test unitari
TEST_DB_URL=jdbc:postgresql://localhost:5432/retail_test mvn verify   # + 31 di integrazione su PostgreSQL reale
python3 tools/smoke_test.py                                      # 44 controlli end-to-end su un'istanza avviata
```

I test di integrazione **azzerano lo schema** del database indicato: il nome deve contenere `test`, altrimenti si rifiutano di partire. Il modello OpenAI è sostituito da un doppione nei test: nessuna rete, nessun costo.

## Struttura del repository

```text
retail-insight-api/
├── src/main/java/io/github/auticad/retailapi/
│   ├── web/        controller REST e gestione degli errori
│   ├── ai/         router, strumenti, quote, controllo di numeri e Markdown
│   ├── security/   Spring Security, utenti, blocco dopo i tentativi
│   ├── data/       accesso al database
│   ├── domain/     logica di dominio del corso (prodotti, KPI, promozioni, meteo)
│   ├── rag/        suddivisione dei documenti e indicizzazione
│   └── config/     DataSource, Spring AI, proprietà
├── src/main/resources/{db/migration, prompts}/
├── src/test/       unitari e di integrazione (*IT)
├── frontend/       React 19 + Vite + Tabler
├── knowledge/      documenti aziendali di esempio (indicizzabili)
├── data/           vendite e recensioni di prova (CSV)
├── tools/          server OpenAI di prova, test end-to-end
├── documentazione/ documentazione dettagliata con grafici Mermaid
└── docs/           sito GitHub Pages (presentazione, screenshot, guide)
```

## Documentazione

1. [Architettura](documentazione/01-architettura.md)
2. [Sicurezza](documentazione/02-sicurezza.md)
3. [Il chatbot](documentazione/03-chatbot.md)
4. [Database](documentazione/04-database.md)
5. [API](documentazione/05-api.md)
6. [Installazione e rilascio](documentazione/06-installazione-e-deploy.md)
7. [Test e valutazione](documentazione/07-test-e-valutazione.md)
8. [Decisioni e limiti](documentazione/08-decisioni-e-limiti.md)

Sito con presentazione e guide del corso: <https://auticad.github.io/retail-insight-api/>

## Limiti noti

- **Nessuna prova con la chiave OpenAI reale.** Il codice è stato eseguito contro un server che imita l'API: sono verificati i percorsi delle richieste, gli strumenti, i controlli e la sicurezza, non la qualità delle risposte del modello. Da controllare alla prima esecuzione: `OPENAI_BASE_URL` con `/v1`, nome del modello, soglia `RAG_MIN_SCORE`.
- Catalogo e scorte stanno in memoria: si azzerano al riavvio (scelta didattica).
- La voce 12 usa l'API pubblica Open-Meteo (rete esterna, a differenza del chatbot).
- La dettatura vocale dipende dal browser (Chrome, Edge, Safari); la lettura ad alta voce usa le voci installate nel sistema.
- Il filtro del fuori ambito è un modello: può sbagliare. La difesa che non dipende dal modello sono i permessi del database.

## About

Progetto di **Pietro Cammise**, studente di intelligenza artificiale in transizione verso ruoli di Data & BI Analyst, con un passato nella gestione di punti vendita retail. Realizzato durante il corso Java + AI (dicembre 2026) come terzo passo del percorso: logica di dominio → agente a riga di comando ([retail-insight-agent](https://github.com/Auticad/retail-insight-agent)) → applicazione web con Spring AI.

- GitHub: [@Auticad](https://github.com/Auticad)
- LinkedIn: [pietrocammise](https://www.linkedin.com/in/pietrocammise)
- CV online: <https://auticad.github.io/cv_cammise/>

## Licenza

[MIT](LICENSE) © 2026 Pietro Cammise.
