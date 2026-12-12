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

## Funzioni (voci 1–15)

| Voce | Metodo e percorso | Accesso |
|---|---|---|
| menu | `GET /api/menu` | utenti |
| 1 | `GET /api/catalog` | utenti |
| 2 | `GET /api/products/{sku}/kpi?quantity=` | utenti |
| 3 | `GET /api/discount?amount=` | utenti |
| 4 | `GET /api/reports/weekly?date=` | utenti |
| 5 | `GET /api/reports/by-store?from=&to=` | utenti |
| 6 | `GET /api/reports/top-products?from=&to=&metric=&limit=` | utenti |
| 7 | `GET /api/reports/by-category?from=&to=` | utenti |
| 8 | `GET /api/reports/compare?from1=&to1=&from2=&to2=` | utenti |
| 9 | `GET /api/promotions/simulate?sku=&quantity=` | utenti |
| 10 | `POST /api/pos/sale` | **amministratori** |
| 11 | `GET /api/reports/export?kind=&from=&to=` (CSV con BOM, separatore `;`) | utenti |
| 12 | `GET /api/weather/impact?store=&month=AAAA-MM` (usa Open-Meteo) | utenti |
| 13 | `GET /api/source` · `POST /api/source` | lettura utenti, cambio **amministratori** |
| 14 | `POST /api/source/import` | **amministratori** |
| 15 | `GET /api/db/analysis?type=&from=&to=&limit=` | utenti |

## Intelligenza artificiale (voci 16–21)

| Voce | Metodo e percorso | Quota | Accesso |
|---|---|---|---|
| 16 | `POST /api/ai/kpi-comment` | `ai` (30/giorno) | utenti |
| 17 | `POST /api/ai/reviews` | `ai` | utenti |
| 18 | `POST /api/ai/monthly-report` | `ai` | utenti |
| 19 | `POST /api/chat/agent` | `chat` (20/giorno) | utenti |
| 21 | `POST /api/chat/assistant` | `chat` | utenti |
| 20 | `POST /api/docs/index` | `index` (5/giorno) | **amministratori** |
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
