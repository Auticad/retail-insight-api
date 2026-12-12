# 2. Sicurezza

## Sintesi

Le difese sono a strati e indipendenti: se il modello sbaglia, resta il codice; se il codice sbaglia, restano i permessi del database. Il chatbot non ha alcuno strumento che esca dall'applicazione.

## Modello delle minacce

| Minaccia | Difesa | Dove si verifica |
|---|---|---|
| Accesso senza credenziali | tutto `/api/**` richiede sessione; solo `/actuator/health` e `/api/auth/csrf` sono pubblici | `SecurityIT.withoutLoginTheApiAnswers401...` |
| Furto o indovinamento di password | BCrypt costo 12; blocco 15 minuti dopo 5 errori; messaggio identico per utente ignoto e password errata | `SecurityIT` (login, blocco, hash) |
| CSRF | token in cookie `XSRF-TOKEN` + header `X-XSRF-TOKEN` su ogni richiesta che modifica | `SecurityIT.stateChangingRequests...` |
| Fissazione della sessione | `changeSessionId` al login | `SecurityConfig` |
| Utente normale che usa funzioni da amministratore | `@EnableMethodSecurity` + `@PreAuthorize("hasRole('ADMIN')")`; il rifiuto diventa 403 (non 500) | `SecurityIT.plainUsersCannot...` |
| Il modello esegue o scrive SQL | nessuno strumento accetta SQL: solo funzioni Java con parametri tipizzati; connessione `agent_ro` | `ReadOnlyDbIT` |
| Il modello legge utenti, quote, conversazioni | `agent_ro` non ha alcun permesso su quelle tabelle | `ReadOnlyDbIT.cannotReadUsers...` |
| Il modello fa uscire dati verso l'esterno | nessuno strumento di rete; CSP `connect-src 'self'`; immagini, link, HTML e URL tolti dalla risposta | `MarkdownSanitizerTest`, `SecurityIT.securityHeadersAreSet` |
| Iniezione di istruzioni nella domanda | la domanda arriva al router tra delimitatori; i caratteri `<` e `>` sono neutralizzati; il testo dei documenti è filtrato in indicizzazione (`ChunkScreen`) | `QuestionRouterTest`, `ChunkScreenTest` |
| Lettura delle conversazioni altrui | ogni conversazione ha un proprietario; se non è tuo, 404 (non 403: non si rivela che esiste) | `ChatServiceIT.aConversationBelongsToItsOwner...` |
| Consumo del budget | quota atomica per utente e giorno (20 chat, 30 report AI, 5 indicizzazioni) | `ChatServiceIT.theTwentyFirstQuestion...` |
| Formula injection nel CSV esportato | le celle che iniziano con `=`, `+`, `-`, `@` ricevono un apice | `DocsAndApiIT.theCsvExport...` |
| Segreti nel repository | solo variabili d'ambiente; `.env` ignorato da git; nessun valore predefinito per le password | `.gitignore`, `application.yaml` |

## Sessione e cookie

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Server
    B->>S: GET /api/auth/csrf
    S-->>B: Set-Cookie XSRF-TOKEN (leggibile dal JavaScript)
    B->>S: POST /api/auth/login (form) + header X-XSRF-TOKEN
    S->>S: BCrypt: confronta con l'hash in app_user
    alt credenziali giuste
        S-->>B: 200 + Set-Cookie RETAIL_SESSION (HttpOnly, SameSite=Lax)
    else sbagliate o account bloccato
        S-->>B: 401 «Credenziali non valide oppure account temporaneamente bloccato»
    end
    B->>S: richieste /api/... con cookie + X-XSRF-TOKEN
    S-->>B: dati o 401/403
```

Il cookie di sessione non è leggibile da JavaScript (`HttpOnly`): una falla XSS non può rubarlo. Il token CSRF invece deve esserlo, per essere rimandato nell'header.

## Blocco dell'account

```mermaid
stateDiagram-v2
    [*] --> Attivo
    Attivo --> Attivo: password sbagliata (contatore + 1)
    Attivo --> Bloccato: 5 errori consecutivi
    Bloccato --> Attivo: scadono i 15 minuti
    Attivo --> Attivo: accesso riuscito (contatore a zero)
    Bloccato --> Bloccato: anche la password giusta è rifiutata
```

## Intestazioni HTTP

| Intestazione | Valore | Scopo |
|---|---|---|
| `Content-Security-Policy` | solo risorse della stessa origine; `connect-src 'self'` | la pagina non può inviare dati a siti esterni |
| `X-Frame-Options` | `DENY` | niente incorporamento in frame (clickjacking) |
| `Referrer-Policy` | `no-referrer` | nessun indirizzo trapela verso altri siti |
| `Permissions-Policy` | `microphone=(self), camera=(), geolocation=()` | il microfono serve alla dettatura, il resto è spento |
| `Strict-Transport-Security` | predefinito Spring | attivo quando si serve via HTTPS |

## Da fare in un ambiente reale (fuori dall'esercizio)

- Servire dietro HTTPS e impostare `COOKIE_SECURE=true`.
- Cambiare tutte le password; usare un gestore di segreti invece del file `.env`.
- Limitare la frequenza delle richieste a livello di proxy (oltre alla quota giornaliera).
- Registrare gli accessi falliti in un sistema di log centralizzato.
- Aggiungere l'autenticazione a due fattori per gli amministratori.
