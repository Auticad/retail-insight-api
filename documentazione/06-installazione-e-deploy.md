# 6. Installazione e rilascio

## Sintesi

Tre modi per avviare il progetto: tutto in Docker, database in Docker con applicazione dall'IDE, oppure senza chiave OpenAI con il server di prova. In tutti i casi i segreti stanno in un file `.env` che **non** va pubblicato.

## Requisiti

| Strumento | Versione | Per che cosa |
|---|---|---|
| JDK | 21 | compilare ed eseguire |
| Maven | 3.9+ | build |
| Node | 22 | interfaccia React |
| Docker Desktop | recente | PostgreSQL con pgvector (e l'applicazione, in modalità A) |
| Chiave OpenAI | — | solo le funzioni AI |

## Passi

```mermaid
flowchart TD
    A["git clone"] --> B["cp .env.example .env"]
    B --> C["compila DB_PASSWORD, AGENT_DB_PASSWORD, APP_ADMIN_PASSWORD"]
    C --> D{"Come vuoi avviare?"}
    D -->|"A: tutto in Docker"| E["docker compose up -d --build"]
    D -->|"B: sviluppo"| F["docker compose up -d db"]
    F --> G["cd frontend, npm ci, npm run build"]
    G --> H["mvn spring-boot:run"]
    E --> I["http://localhost:8080"]
    H --> I
    I --> J["accedi come admin"]
    J --> K["Indicizza i documenti (amministratore)"]
    K --> L["prova l'assistente"]
```

## Il container del database

Il container si chiama **`retail-insight-pgvector`** (immagine `pgvector/pgvector:pg16`): il nome dice a quale progetto appartiene e che cosa contiene. Il volume `retail-insight-pgdata` conserva i dati; la porta 5432 è esposta solo su `127.0.0.1`.

```bash
docker compose ps                                  # stato
docker exec -it retail-insight-pgvector psql -U retail -d retail
docker compose down                                # ferma, i dati restano nel volume
docker compose down -v                             # ferma e CANCELLA i dati
```

## Variabili: errori frequenti

| Sintomo | Causa probabile |
|---|---|
| L'avvio si ferma con «Could not resolve placeholder 'DB_PASSWORD'» | manca `DB_PASSWORD` nel `.env` (non c'è un valore predefinito, apposta) |
| Errore di sintassi in Flyway `V5` | `AGENT_DB_PASSWORD` contiene `'` o `$` |
| Le funzioni AI rispondono 503 | `OPENAI_API_KEY` vuota |
| Voci AI rispondono 503 con la chiave giusta | `OPENAI_BASE_URL` senza `/v1`, o nome del modello non disponibile per la tua chiave |
| Il chatbot dice di indicizzare i documenti | i documenti non sono ancora indicizzati |
| Il login funziona ma si viene riportati alla pagina di accesso su HTTPS | `COOKIE_SECURE` non coerente con il protocollo |
| Nessun utente per accedere | `APP_ADMIN_PASSWORD` vuota o più corta di 12 caratteri |

## Rilascio su GitHub e GitHub Pages

```bash
git remote add origin https://github.com/Auticad/retail-insight-api.git
git push -u origin main --tags
```

Poi, nelle impostazioni del repository: **Settings → Pages → Build and deployment → Deploy from a branch → Branch `main`, cartella `/docs`**. Il sito sarà su `https://auticad.github.io/retail-insight-api/`. La cartella `docs/` contiene solo file statici (HTML, immagini); i grafici Mermaid sono disegnati nel browser da una libreria caricata da `cdn.jsdelivr.net`.

Prima del `push` controlla che non ci siano segreti:

```bash
git ls-files | grep -E "(^|/)\.env$"       # non deve stampare nulla
git grep -nE "sk-[A-Za-z0-9_-]{20,}"       # non deve trovare nulla
```

## Aggiornare il sito `docs/`

La pagina `docs/documentazione.html` è generata dai file in `documentazione/`:

```bash
python3 tools/build_pages.py
```
