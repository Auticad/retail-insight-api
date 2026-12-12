# 4. Database

## Sintesi

PostgreSQL 16 con l'estensione `pgvector`. Lo schema è creato e fatto evolvere da **Flyway** (sei migrazioni in `src/main/resources/db/migration`); una migrazione applicata non si modifica, si aggiunge la successiva.

## Modello dei dati

```mermaid
erDiagram
    stores ||--o{ sales : "vende"
    products ||--o{ sales : "è venduto"
    categories ||--o{ products : "raggruppa"
    app_user ||--o{ usage_counter : "consuma"
    app_user ||--o{ chat_conversation : "possiede"
    app_user ||--o{ agent_memory : "ha"
    chat_conversation ||--o{ spring_ai_chat_memory : "contiene"

    stores {
        varchar store_id PK
        varchar name
        varchar city
        numeric sqm
    }
    categories {
        smallint category_id PK
        varchar name
    }
    products {
        varchar sku PK
        varchar name
        smallint category_id FK
        numeric list_price
        numeric unit_cost
    }
    sales {
        bigint sale_id PK
        varchar store_id FK
        varchar sku FK
        date sale_date
        int quantity
        numeric unit_price
    }
    app_user {
        varchar username PK
        varchar password_hash
        varchar role
        boolean enabled
        int failed_attempts
        timestamptz locked_until
    }
    usage_counter {
        varchar username PK
        varchar bucket PK
        date usage_day PK
        int used
    }
    chat_conversation {
        uuid id PK
        varchar username FK
        varchar mode
    }
    agent_memory {
        varchar username PK
        varchar mem_key PK
        text mem_value
        timestamptz expires_at
    }
    spring_ai_chat_memory {
        varchar conversation_id
        text content
        varchar type
        bigint sequence_id
    }
    board_notice {
        bigint id PK
        varchar title
        varchar body
        varchar level "INFO o IMPORTANTE"
        varchar author
        timestamptz created_at
        date expires_on
    }
    activity_log {
        bigint id PK
        timestamptz at
        varchar username
        varchar action
        varchar detail
    }
    doc_chunks {
        uuid id PK
        text content
        json metadata
        vector embedding "1536 dimensioni"
    }
```

`doc_chunks` non ha chiavi esterne: è la tabella gestita dal `VectorStore` di Spring AI. La vista `v_sales_enriched` unisce vendite, negozi, prodotti e categorie e calcola `revenue` e `margin`.

## Migrazioni

| File | Contenuto |
|---|---|
| `V1__schema.sql` | estensione `vector`, negozi, categorie, prodotti, vendite, vista `v_sales_enriched` |
| `V2__reference_data.sql` | negozi, categorie e prodotti di esempio |
| `V3__app_tables.sql` | utenti, quote, conversazioni, memoria breve e lunga |
| `V4__doc_chunks.sql` | `doc_chunks` con `vector(1536)` e indice HNSW (distanza coseno) |
| `V5__agent_readonly.sql` | ruolo `agent_ro` e i suoi `GRANT` (solo `SELECT` su vista e `doc_chunks`) |
| `V6__board_and_activity.sql` | `board_notice` (avvisi, scadenza facoltativa) e `activity_log` (accessi e operazioni sensibili). **Nessun `GRANT` ad `agent_ro`**: il chatbot non le vede, e `ReadOnlyDbIT` lo verifica |

## Permessi

```mermaid
flowchart LR
    subgraph OWN["Proprietario"]
        O1["tutte le tabelle: lettura e scrittura"]
    end
    subgraph RO["agent_ro"]
        R1["SELECT v_sales_enriched"]
        R2["SELECT doc_chunks"]
    end
    RO -.->|"permission denied"| X["app_user · usage_counter<br/>chat_conversation · agent_memory<br/>spring_ai_chat_memory · sales · products<br/>stores · categories<br/>board_notice · activity_log"]
```

La password di `agent_ro` viene da `AGENT_DB_PASSWORD` tramite il segnaposto Flyway `${agentPassword}`: per questo non può contenere apici né il simbolo `$`. Se il ruolo esiste già (altro database sullo stesso server) la migrazione ne aggiorna la password.

## Quote

La tabella `usage_counter` ha una riga per utente, categoria (`chat`, `ai`, `index`) e giorno. Tutte le funzioni AI «a un colpo» (commento KPI, report mensile, recensioni, briefing, anomalie, ricerca nei documenti, bozza di avviso) condividono la categoria `ai` (30 al giorno); se il modello fallisce, la quota è restituita (`UsageLimiter.job`). L'incremento è una sola istruzione, quindi due richieste contemporanee non possono superare il limite:

```sql
INSERT INTO usage_counter (username, bucket, usage_day, used)
VALUES (:u, :b, :day, 1)
ON CONFLICT (username, bucket, usage_day)
DO UPDATE SET used = usage_counter.used + 1
WHERE usage_counter.used < :limit
RETURNING used;      -- nessuna riga restituita = limite raggiunto
```

Il giorno è calcolato nel fuso `Europe/Rome`.

## Dati di prova: tre anni di vendite

`data/sales.csv` ha 54.872 righe, da 2023-12-01 a 2026-11-30, per un totale di 10.174.365,37 euro. Le 5.019 righe di settembre-novembre 2026 (866.593,63 euro) sono quelle originali del corso e restano invariate byte per byte; il resto è generato da `tools/generate_sales.py` con seme fisso (20261212), quindi il file si rigenera identico. Il generatore parte dalle basi di ogni negozio e giorno della settimana misurate sull'ultimo trimestre, applica stagionalità mensile, crescita annua per negozio (da -4% a +6%), rumore lognormale, chiusure per Natale, Capodanno e Pasqua e una chiusura di Desio dal 3 al 23 febbraio 2025 (utile per mostrare un negozio non comparabile nel LFL). Sono **dati sintetici**: rendono sensati i confronti sull'anno prima, non descrivono un'azienda reale.

`DataBootstrap` importa il CSV solo se la tabella `sales` è vuota. Chi ha già un database della versione 1.0 deve reimportare: «Importa il CSV nel database» con «Sostituisci tutto», oppure `docker compose down -v`.
