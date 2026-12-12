# 5. API

## Sintesi

Tutte le API sono sotto `/api`, rispondono in JSON e richiedono la sessione (cookie `RETAIL_SESSION`). Le richieste che modificano dati richiedono anche l'header `X-XSRF-TOKEN` (valore del cookie `XSRF-TOKEN`). Gli errori hanno sempre la forma standard Problem Details (RFC 9457: `title`, `status`, `detail`) e non rivelano dettagli interni: l'errore tecnico completo resta nel log del server.

## Autenticazione

| Metodo e percorso | Descrizione | Accesso |
|---|---|---|
| `GET /api/auth/csrf` | imposta il cookie `XSRF-TOKEN` | pubblico |
| `POST /api/auth/login` | form `username` + `password` (`application/x-www-form-urlencoded`) | pubblico (con CSRF) |
| `POST /api/auth/logout` | chiude la sessione (204) | utenti |
| `GET /api/auth/me` | utente corrente e ruolo | utenti |
| `GET /actuator/health` | stato del servizio, senza dettagli | pubblico |

## Funzioni

| Funzione | Metodo e percorso | Accesso |
|---|---|---|
| menu | `GET /api/menu` | utenti |
| Catalogo | `GET /api/catalog` | utenti |
| KPI di un prodotto | `GET /api/products/{sku}/kpi?quantity=` | utenti |
| Sconto su uno scontrino | `GET /api/discount?amount=` | utenti |
| Report settimanale | `GET /api/reports/weekly?date=` | utenti |
| Fatturato per negozio | `GET /api/reports/by-store?from=&to=` | utenti |
| Classifica prodotti | `GET /api/reports/top-products?from=&to=&metric=&limit=` | utenti |
| Margine per categoria | `GET /api/reports/by-category?from=&to=` | utenti |
| Confronto tra due periodi | `GET /api/reports/compare?from1=&to1=&from2=&to2=` | utenti |
| Confronto LFL con l'anno prima | `GET /api/reports/lfl?from=&to=` (periodo spostato di 364 giorni) | utenti |
| Simulatore di promozioni | `GET /api/promotions/simulate?sku=&quantity=` | utenti |
| Vendita al banco | `POST /api/pos/sale` | **amministratori** |
| Esporta in CSV | `GET /api/reports/export?kind=&from=&to=` (CSV con BOM, separatore `;`) | utenti |
| Meteo e vendite | `GET /api/weather/impact?store=&month=AAAA-MM` (usa Open-Meteo) | utenti |
| Sorgente dei dati | `GET /api/source` · `POST /api/source` | lettura utenti, cambio **amministratori** |
| Importa il CSV | `POST /api/source/import` | **amministratori** |
| Analisi dal database | `GET /api/db/analysis?type=&from=&to=&limit=` | utenti |
| Calcolatrice commerciale | `GET /api/calc/margin?cost=&price=` · `/api/calc/price?cost=&margin=` · `/api/calc/vat?amount=&rate=&base=` (aliquote 22, 10, 5, 4; `NET` o `GROSS`) · `/api/calc/discount?price=&pct=` | utenti |
| Soglia di riordino | `GET /api/reports/reorder?days=7..90&target=7..60` | utenti |
| Anomalie (senza AI) | `GET /api/reports/outliers?days=7..90` | utenti |
| Bacheca avvisi | `GET /api/board` · `GET /api/board/latest` · `POST /api/board` · `DELETE /api/board/{id}` | lettura utenti, pubblicazione e eliminazione **amministratori** |
| Registro attività | `GET /api/admin/activity?limit=1..200` | **amministratori** |

## Intelligenza artificiale

| Funzione | Metodo e percorso | Quota | Accesso |
|---|---|---|---|
| Commento ai KPI | `POST /api/ai/kpi-comment` | `ai` (30/giorno) | utenti |
| Classifica le recensioni | `POST /api/ai/reviews` | `ai` | utenti |
| Report mensile | `POST /api/ai/monthly-report` | `ai` | utenti |
| Briefing del giorno | `POST /api/ai/briefing` | `ai` | utenti |
| Anomalie con commento | `POST /api/ai/outliers` (corpo `{"days": 30}`) | `ai` | utenti |
| Cerca nei documenti | `POST /api/ai/doc-search` (corpo `{"query": "resi e cambi"}`, 3-200 caratteri; 409 se i documenti non sono indicizzati) | `ai` | utenti |
| Bozza di avviso | `POST /api/ai/notice-draft` (corpo `{"topic": "..."}`, 5-300 caratteri) | `ai` | **amministratori** |
| Agente | `POST /api/chat/agent` | `chat` (20/giorno) | utenti |
| Assistente | `POST /api/chat/assistant` | `chat` | utenti |
| Indicizza i documenti | `POST /api/docs/index` | `index` (5/giorno) | **amministratori** |
| — | `GET /api/chat/quota` · `GET /api/chat/memory` · `DELETE /api/chat/memory/{key}` | — | utenti |

Corpo di `POST /api/chat/assistant`:

```json
{ "conversationId": null, "question": "Quanto ha fatturato ogni negozio a novembre?" }
```

Risposta:

```json
{
  "conversationId": "b7f2…",
  "answer": "**Fatturato per negozio** …",
  "route": "DATA",
  "sources": [],
  "warnings": [],
  "remaining": 19,
  "limit": 20
}
```

## Errori

Le risposte generate dai controller usano Problem Details (RFC 9457). Le risposte prodotte direttamente da Spring Security (login fallito, 401 senza sessione, 403 per CSRF o ruolo) hanno un corpo più semplice, `{"error": "..."}`, o nessun corpo.

| Stato | Quando |
|---|---|
| 400 | parametro mancante o non valido, domanda vuota o più lunga di 500 caratteri |
| 401 | nessuna sessione, o credenziali errate / account bloccato (messaggio generico) |
| 403 | token CSRF assente o ruolo insufficiente |
| 404 | risorsa inesistente, **oppure conversazione di un altro utente** |
| 409 | operazione non possibile nello stato attuale (per esempio documenti non indicizzati) |
| 429 | quota giornaliera esaurita |
| 503 | funzione AI non attiva (manca la chiave) o provider non raggiungibile |

Esempio di corpo di errore:

```json
{
  "title": "Too Many Requests",
  "status": 429,
  "detail": "Hai raggiunto il limite di 20 richieste al giorno per questa funzione. È un esercizio didattico: il contatore riparte domani (fuso Europe/Rome)."
}
```
