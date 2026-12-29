# Retail Insight API

Applicazione web didattica su vendite di una catena di negozi: **29 funzioni** scelte da un'interfaccia React (Tabler), accesso protetto da Spring Security, e un **chatbot che risponde solo sul contenuto del database** (dati di vendita e documenti aziendali), con risposte in Markdown, lettura vocale e un massimo di 20 domande al giorno per utente.

[![CI](https://github.com/Auticad/retail-insight-api/actions/workflows/ci.yml/badge.svg)](https://github.com/Auticad/retail-insight-api/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-blue)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen)
![Spring AI 2.0](https://img.shields.io/badge/Spring%20AI-2.0-brightgreen)
![PostgreSQL 16 + pgvector](https://img.shields.io/badge/PostgreSQL%2016-pgvector-336791)
![Licenza MIT](https://img.shields.io/badge/licenza-MIT-lightgrey)

> Esercizio del corso Java + AI (docente M. Mincone). Non è un prodotto: i dati sono di prova e i limiti sono scelti per tenere sotto controllo il costo di un esercizio.
> Evoluzione di [retail-insight-agent](https://github.com/Auticad/retail-insight-agent): lo stesso dominio e le stesse idee (agente con strumenti, RAG con pgvector, risposte verificate), che là girano da riga di comando con un modello locale (Ollama) e qui diventano un'applicazione web con Spring AI e OpenAI.

## In breve

| | |
|---|---|
| **Che cosa fa** | Catalogo, KPI, sconti, promozioni, report per negozio / prodotto / categoria con confronto a parità di perimetro (LFL), calcolatrice commerciale, soglia di riordino, bacheca avvisi, registro attività, export CSV, vendita al banco; briefing del giorno, anomalie di incasso, ricerca nei documenti, bozza di avviso, commenti e report generati con Spring AI e OpenAI; chatbot su dati e documenti aziendali. Dati di prova su tre anni (dicembre 2023 – novembre 2026) |
| **Come è fatto** | Spring Boot 4.1 · Spring AI 2.0 · PostgreSQL 16 con pgvector · Flyway · React 19 + Tabler · Docker Compose |
| **Dove la sicurezza conta** | Login con sessione e CSRF, password con BCrypt, blocco dopo 5 tentativi, utente del database a sola lettura per il chatbot, nessuna chiamata verso l'esterno dagli strumenti del chatbot |
| **Stato della verifica** | 177 test unitari e 47 di integrazione su PostgreSQL reale; 67 controlli end-to-end con un server OpenAI simulato. **Chiave OpenAI reale**: le funzioni AI della versione 1.0.1 sono state provate dall'autore; quelle aggiunte nella 1.1 e la qualità delle risposte non ancora: vedi [Limiti noti](#limiti-noti) |

## Screenshot

> Gli screenshot sono stati generati con il **server OpenAI di prova** incluso nel repository (`tools/mock-openai`), non con un modello reale: le risposte del chatbot e dei report AI mostrano la struttura, non la qualità di un modello.

| Accesso | Home: le funzioni a schede |
|---|---|
| ![Pagina di accesso](docs/assets/screenshots/01-login.png) | ![Home con le funzioni a schede](docs/assets/screenshots/02-home.png) |

| Classifica prodotti | Fatturato per negozio |
|---|---|
| ![Classifica prodotti](docs/assets/screenshots/03-classifica.png) | ![Fatturato per negozio](docs/assets/screenshots/04-negozi.png) |

| Chatbot: dati, documenti e rifiuto del fuori ambito | Report mensile generato con l'AI |
|---|---|
| ![Chatbot](docs/assets/screenshots/05-chat.png) | ![Report AI](docs/assets/screenshots/06-report-ai.png) |

| Classificazione delle recensioni | Commento ai KPI |
|---|---|
| ![Recensioni](docs/assets/screenshots/07-recensioni.png) | ![Commento ai KPI](docs/assets/screenshots/09-commento-kpi.png) |

| Home, gruppo «Intelligenza artificiale» (icone con descrizione) | Anomalie di incasso (confronto con lo stesso giorno della settimana) |
|---|---|
| ![Home, funzioni AI](docs/assets/screenshots/02b-home-ai.png) | ![Anomalie](docs/assets/screenshots/13-anomalie.png) |

| Briefing del giorno | Soglia di riordino |
|---|---|
| ![Briefing](docs/assets/screenshots/12-briefing.png) | ![Riordino](docs/assets/screenshots/11-riordino.png) |

| Calcolatrice commerciale | Bacheca avvisi (amministratore) |
|---|---|
| ![Calcolatrice](docs/assets/screenshots/10-calcolatrice.png) | ![Bacheca](docs/assets/screenshots/16-bacheca.png) |

## Le 29 funzioni

Le funzioni sono **schede raggruppate** nella home (Analisi, Prodotti, Operazioni, Intelligenza artificiale, Amministrazione) con una ricerca per nome; le schede non hanno numeri. Il server descrive ogni funzione (`GET /api/menu`: nome breve, gruppo, parametri, azioni), quindi l'interfaccia non ha una pagina scritta a mano per funzione. Un'icona a scintille indica le funzioni che usano l'AI, un lucchetto quelle riservate (in tutto o in parte) agli amministratori; entrambe hanno una descrizione al passaggio del mouse. L'assistente e l'agente conversazionale stanno nel riquadro «Chiedi qualcosa» in alto, insieme alla quota di domande rimaste, e sotto compare la bacheca degli ultimi avvisi.

| Gruppo | Funzioni | Accesso |
|---|---|---|
| Analisi | Report settimanale · Fatturato per negozio · Classifica prodotti · Margine per categoria · Confronto tra due periodi (anche LFL, cioè a parità di perimetro, con l'anno prima) · Meteo e vendite · Analisi dal database | utenti |
| Prodotti | Catalogo · KPI di un prodotto · Sconto su uno scontrino · Simulatore di promozioni · **Calcolatrice commerciale** (margine, prezzo per un margine voluto, IVA, sconti) · **Soglia di riordino** (giorni di scorta e pezzi da ordinare) | utenti |
| Operazioni | Vendita al banco · Esporta in CSV · **Bacheca avvisi** | vendita e pubblicazione/eliminazione degli avvisi: **amministratori** |
| Intelligenza artificiale | Assistente su dati e documenti · Agente conversazionale · **Briefing del giorno** · **Anomalie nelle vendite** · **Cerca nei documenti** · **Bozza di avviso** · Commento ai KPI · Report mensile · Classifica le recensioni | utenti, con quota; la bozza di avviso: **amministratori** |
| Amministrazione | Sorgente dei dati · Importa il CSV · Indicizza i documenti · **Registro attività** | **amministratori** (la sorgente si legge da tutti) |

Le funzioni in grassetto sono quelle aggiunte nella versione 1.1. Le funzioni AI usano Spring AI con OpenAI: modello di chat da `OPENAI_CHAT_MODEL`, embedding `text-embedding-3-small` (1536 dimensioni).

**Confronto a parità di perimetro (LFL).** Nel commercio le vendite si confrontano su negozi comparabili. Il confronto LFL sposta il periodo di 364 giorni (52 settimane esatte, stessi giorni della settimana) e include nel totale solo i negozi che hanno venduto in almeno il 90% dei giorni di entrambi i periodi: un negozio chiuso per lavori non falsa il risultato, ma resta visibile con l'indicazione «non comparabile». Le anomalie di incasso usano lo stesso principio: ogni giorno è confrontato con gli stessi giorni della settimana dello stesso negozio nelle otto settimane prima e dopo.

**Dati di prova.** `data/sales.csv` contiene 54.872 righe da dicembre 2023 a novembre 2026. Le 5.019 righe di settembre-novembre 2026 sono quelle originali del corso, rimaste invariate; il resto è generato in modo pseudo-casuale e riproducibile da `tools/generate_sales.py` (stagionalità, crescita annua per negozio, chiusure per Natale, Capodanno e Pasqua, una chiusura prolungata del negozio di Desio nel febbraio 2025). Sono dati inventati: servono a rendere sensati confronti sull'anno prima e anomalie, non a descrivere un'azienda vera.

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

Al primo avvio con una tabella `sales` vuota l'applicazione importa `data/sales.csv`. Per attivare il chatbot sui documenti, accedi come amministratore e usa la funzione **Indicizza i documenti** (8 file in `knowledge/company`, 12 frammenti). Se hai già un database creato con la versione 1.0, l'importazione automatica non riparte (la tabella non è vuota): usa «Importa il CSV nel database» con «Sostituisci tutto», oppure `docker compose down -v` per ripartire da zero. La migrazione `V6` (bacheca e registro attività) si applica da sola.

## Configurazione

Tutte le impostazioni sono variabili d'ambiente (o righe del file `.env`, mai pubblicato). L'elenco completo è in [`.env.example`](.env.example).

| Variabile | Significato | Predefinito |
|---|---|---|
| `OPENAI_API_KEY` | chiave OpenAI, meglio come variabile d'ambiente del computer (vale più del `.env`); senza, le funzioni AI rispondono 503 e il resto funziona | vuota |
| `OPENAI_BASE_URL` | **deve terminare con `/v1`** | `https://api.openai.com/v1` |
| `OPENAI_CHAT_MODEL` | modello di chat | `gpt-6-luna` |
| `OPENAI_REASONING_EFFORT` | ragionamento del modello; con `gpt-6-luna` l'assistente e l'agente (Chat Completions con strumenti) richiedono `none` | `none` |
| `DB_PASSWORD` | password del proprietario del database | obbligatoria |
| `AGENT_DB_PASSWORD` | password dell'utente a sola lettura (senza `'` né `$`) | obbligatoria |
| `APP_ADMIN_PASSWORD` | password dell'amministratore, almeno 12 caratteri | nessun amministratore |
| `CHAT_QUESTIONS_PER_DAY` | domande al giorno per utente | `20` |
| `COOKIE_SECURE` | `true` quando l'applicazione è servita via HTTPS | `false` |

## Sicurezza

- Password salvate solo come hash BCrypt (costo 12); login con messaggio identico per utente ignoto e password errata; blocco dell'account per 15 minuti dopo 5 tentativi.
- Sessione in cookie `HttpOnly` con `SameSite=Lax`; protezione CSRF con token in cookie e header `X-XSRF-TOKEN`; identificativo di sessione rigenerato al login.
- Ruoli `ADMIN` e `USER`: le operazioni che scrivono (vendita al banco, cambio sorgente, importazione, indicizzazione, pubblicazione di avvisi, bozza di avviso) e il registro attività sono riservati agli amministratori (`@PreAuthorize`). Il registro conserva accessi e operazioni sensibili per 90 giorni e non è leggibile dall'utente a sola lettura del chatbot.
- Intestazioni: `Content-Security-Policy` (`connect-src 'self'`), `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy` (microfono solo dalla stessa origine), HSTS dietro HTTPS.
- Il chatbot lavora con un utente di database **a sola lettura** su due relazioni: anche un errore di programmazione non gli darebbe accesso a utenti, quote o conversazioni.
- Segreti solo in variabili d'ambiente; `.env` è nel `.gitignore`; l'immagine Docker non contiene segreti.

Dettagli e modello delle minacce: [documentazione/02-sicurezza.md](documentazione/02-sicurezza.md).

## Test

```bash
mvn test                                                         # 177 test unitari
TEST_DB_URL=jdbc:postgresql://localhost:5432/retail_test mvn verify   # + 47 di integrazione su PostgreSQL reale
python3 tools/smoke_test.py                                      # 67 controlli end-to-end su un'istanza avviata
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
├── tools/          server OpenAI di prova, test end-to-end, generatore dei dati di prova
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
9. [Funzioni aggiunte nella versione 1.1](documentazione/09-funzioni-aggiunte.md)

Sito con presentazione e guide del corso: <https://auticad.github.io/retail-insight-api/>

## Limiti noti

- **Prova con la chiave OpenAI reale limitata alla versione 1.0.1.** Le funzioni AI della 1.0.1 (tra cui assistente e agente) sono state provate dall'autore con il servizio reale e il modello `gpt-6-luna`: il primo uso ha mostrato un difetto (con questo modello le funzioni con strumenti richiedono `reasoning-effort: none`), corretto e poi riconfermato. Non sono state provate con il servizio reale le quattro funzioni AI aggiunte nella 1.1 (briefing del giorno, commento alle anomalie, ricerca nei documenti, bozza di avviso). Non c'è una valutazione sistematica della qualità delle risposte e la soglia `RAG_MIN_SCORE` (0,30) non è tarata. I test automatici, i controlli end-to-end e gli screenshot usano il server simulato.
- Catalogo e scorte stanno in memoria: si azzerano al riavvio (scelta didattica).
- La funzione «Meteo e vendite» usa l'API pubblica Open-Meteo (rete esterna, a differenza del chatbot).
- La dettatura vocale dipende dal browser (Chrome, Edge, Safari); la lettura ad alta voce usa le voci installate nel sistema.
- Le anomalie di incasso sono un segnale statistico (mediana e scarto assoluto mediano su circa 17 giorni omologhi): su 90 giorni ne segnala circa il 3,5% dei giorni-negozio, perché con pochi campioni la stima è rumorosa. Non dicono *perché* un giorno è anomalo; il commento AI lo dichiara e non inventa cause.
- I dati a tre anni sono sintetici: il confronto LFL e le anomalie dimostrano il metodo, non il comportamento di una catena reale.
- Il filtro del fuori ambito è un modello: può sbagliare. La difesa che non dipende dal modello sono i permessi del database.

## About

Progetto di **Pietro Cammise**, studente di intelligenza artificiale in transizione verso ruoli di Data & BI Analyst, con un passato nella gestione di punti vendita retail. Realizzato durante il corso Java + AI (dicembre 2026) come terzo passo del percorso: logica di dominio → agente a riga di comando ([retail-insight-agent](https://github.com/Auticad/retail-insight-agent)) → applicazione web con Spring AI.

- GitHub: [@Auticad](https://github.com/Auticad)
- LinkedIn: [pietrocammise](https://www.linkedin.com/in/pietrocammise)
- CV online: <https://auticad.github.io/cv_cammise/>

## Licenza

[MIT](LICENSE) © 2026 Pietro Cammise.
