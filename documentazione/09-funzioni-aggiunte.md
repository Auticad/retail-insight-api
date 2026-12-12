# 9. Funzioni aggiunte nella versione 1.1

## Sintesi

La versione 1.1 porta le funzioni da 21 a 29 e riorganizza la home. Quattro funzioni sono **senza AI** (calcolatrice commerciale, bacheca avvisi, soglia di riordino, registro attività) e quattro **con AI** (briefing del giorno, anomalie nelle vendite, cerca nei documenti, bozza di avviso). Sono pensate per un responsabile commerciale: cifre calcolate dal codice, modello usato solo per scrivere o per cercare. Le vendite si confrontano **a parità di perimetro (LFL)**, come si fa nel commercio, e i dati di prova coprono tre anni perché il confronto con l'anno prima abbia senso.

## Principio comune: il codice calcola, il modello scrive

```mermaid
flowchart LR
    DB[("Vendite<br/>3 anni")] --> CALC["Calcolo nel codice<br/>(funzioni pure, testate)"]
    CALC --> TAB["Tabella dei fatti<br/>numeri e percentuali ammessi"]
    TAB --> LLM["Modello:<br/>scrive il testo"]
    LLM --> GUARD{"NumberGuard:<br/>ogni cifra è nei fatti?"}
    GUARD -->|sì| OUT["Markdown pulito<br/>(senza link né HTML)"]
    GUARD -->|no| RETRY["una riscrittura<br/>con l'elenco delle cifre errate"] --> GUARD2{"ancora errate?"}
    GUARD2 -->|no| OUT
    GUARD2 -->|sì| WARN["testo + avviso:<br/>verifica a mano"]
```

È lo stesso schema del chatbot (documentazione/03). Il controllo coglie le cifre inventate, non quelle giuste attribuite alla cosa sbagliata: per questo il testo è sempre accompagnato dalla tabella o dalla nota che dichiara i dati usati.

## Confronto a parità di perimetro (LFL)

Funzione «Confronto tra due periodi», azione «Confronto LFL con l'anno prima» (`GET /api/reports/lfl?from=&to=`).

```mermaid
flowchart TB
    P["Periodo scelto<br/>es. 1-30 novembre 2026"] --> S["Stesso periodo spostato di 364 giorni<br/>(52 settimane: stessi giorni della settimana)"]
    S --> C{"Per ogni negozio:<br/>ha venduto in almeno il 90% dei giorni<br/>di entrambi i periodi?"}
    C -->|sì| COMP["comparabile:<br/>entra nel totale LFL"]
    C -->|no| NON["non comparabile:<br/>mostrato, escluso dal totale"]
    COMP --> TOT["variazione LFL = somma dei periodi dei soli comparabili"]
```

- Si usano 364 giorni e non un anno di calendario perché il 1° novembre 2026 è una domenica e il 1° novembre 2025 un sabato: il confronto sarebbe falsato dal giorno della settimana.
- Un negozio chiuso per lavori (Desio, 3-23 febbraio 2025, nei dati di prova) non fa sembrare enorme la crescita dell'anno dopo: resta in tabella con l'indicazione «non comparabile».
- Se l'anno prima non è nei dati (per esempio dicembre 2023, il primo mese), la funzione lo dichiara invece di calcolare.
- La soglia del 90% (`LikeForLike.MIN_OPEN_SHARE`) è una scelta di progetto, non una definizione contabile.

## Anomalie nelle vendite

Funzione «Anomalie nelle vendite»: «Mostra le anomalie» (senza AI, `GET /api/reports/outliers?days=`) e «Commenta con l'AI» (`POST /api/ai/outliers`).

Un giorno è anomalo se l'incasso di quel negozio si discosta dal **normale per quel giorno della settimana**. La baseline è locale: i giorni omologhi (stesso negozio, stesso giorno della settimana) delle otto settimane prima e dopo; la finestra è centrata sul giorno e **lo comprende**, come in una media mobile, il che rende il test un po' più prudente.

```mermaid
flowchart LR
    D["Giorno-negozio<br/>es. Monza, venerdì 13/11"] --> W["Omologhi: venerdì di Monza<br/>nelle 8 settimane prima e dopo<br/>(minimo 6, altrimenti si salta)"]
    W --> M["mediana"] --> Z["z = 0,6745 × (incasso − mediana) / MAD"]
    W --> MAD["MAD = scarto assoluto mediano"] --> Z
    Z --> T{"|z| ≥ 3,5 ?"}
    T -->|sì| A["anomalia:<br/>sopra o sotto il solito"]
    T -->|no| N["normale"]
```

Perché non media e deviazione standard su tutto il periodo: un sabato di saldi sembrerebbe «anomalo» rispetto a un martedì qualunque, e pochi valori estremi trascinano media e deviazione. Mediana e MAD sono robuste (punteggio z modificato, Iglewicz e Hoaglin).

**Limiti.** Con circa 17 omologhi la stima è rumorosa: sui dati di prova la soglia segnala circa il 3,5% dei giorni-negozio su 90 giorni, più di quanto prevederebbe una distribuzione normale. L'AI riceve la tabella già calcolata, scrive un commento breve e **non propone cause** (chiusure, errori di cassa e promozioni sono ipotesi da verificare da una persona). Se non ci sono anomalie il modello non viene nemmeno chiamato.

## Briefing del giorno

`POST /api/ai/briefing`. Il codice (`BriefingFacts`) calcola per l'ultimo giorno con vendite: fatturato, confronto con la media degli stessi giorni della settimana delle otto settimane precedenti e con il giorno omologo dell'anno prima (364 giorni, solo sui negozi che hanno venduto in entrambi i giorni), negozio migliore, prodotto più venduto, fino a tre prodotti urgenti (scorta per meno di 7 giorni) e i titoli degli ultimi avvisi in bacheca. Il modello trasforma quei fatti in poche righe.

Due difese contro i testi scritti da persone: i **titoli degli avvisi** sono dati, non istruzioni (il prompt lo dichiara e `QuestionRouter.neutralize` sostituisce `<` e `>` con ‹ e ›, così un titolo non può chiudere il tag `<briefing>`); e ogni cifra del testo deve comparire nei fatti. Se il modello fallisce la quota è restituita.

## Calcolatrice commerciale

Quattro azioni, tutte formule dichiarate nelle note del risultato (`CommercialCalculator`, `GET /api/calc/...`):

| Azione | Formula | Note |
|---|---|---|
| Margine di un prodotto | margine = (prezzo − costo) / prezzo | si distingue dal **ricarico** = (prezzo − costo) / costo |
| Prezzo per un margine voluto | prezzo = costo / (1 − margine) | il margine deve essere inferiore al 100% |
| IVA | aggiungi o scorpora (aliquote 22, 10, 5, 4) | `NET`: l'importo è senza IVA; `GROSS`: con IVA |
| Sconto | prezzo × (1 − sconto) | |

Esempio: costo 60 euro, margine voluto 40% → prezzo 100 euro (non 84 euro: il 40% sul costo darebbe un margine del 28,6% sul prezzo).

## Soglia di riordino

`GET /api/reports/reorder?days=&target=`. Per ogni prodotto: media di pezzi venduti al giorno nella finestra (7-90 giorni), giorni di copertura con la scorta attuale, pezzi da ordinare per arrivare ai giorni voluti (7-60). Stato: **Urgente** sotto 7 giorni di copertura, **Attenzione**, **Ok**, **Senza vendite**.

È un calcolo volutamente semplice: niente stagionalità né tempi di consegna del fornitore. Segnala i prodotti da guardare, non sostituisce un sistema di approvvigionamento. Le scorte sono quelle in memoria dell'applicazione (decisione 11 in documentazione/08).

## Bacheca avvisi e registro attività

- **Bacheca**: tutti leggono, solo gli amministratori pubblicano ed eliminano. Titolo fino a 120 caratteri, testo fino a 600 in chiaro (niente Markdown né HTML), livello `INFO` o `IMPORTANTE`, scadenza facoltativa entro 365 giorni. Gli ultimi avvisi attivi compaiono nella home. L'interfaccia mostra solo testo: non interpreta HTML.
- **Bozza di avviso** (solo amministratori): l'AI propone titolo e testo da un argomento di 5-300 caratteri. Prima di mostrarli, ogni numero deve comparire nell'argomento; link, HTML e Markdown sono rimossi (`NoticeDraft.plain`). La bozza **non viene pubblicata**: la rilegge e la pubblica una persona.
- **Registro attività** (solo amministratori): accessi riusciti, vendite al banco, importazioni, indicizzazioni, avvisi pubblicati ed eliminati; righe di 90 giorni al massimo, ripulite a ogni accesso. Non contiene password né testo delle domande al chatbot. Non ha una chiave esterna verso gli utenti, quindi sopravvive alla cancellazione di un account.

Le due tabelle non sono concesse ad `agent_ro` (migrazione `V6`): il chatbot non può leggerle.

## Cerca nei documenti

`POST /api/ai/doc-search`. Ricerca per somiglianza (embedding) sui frammenti dei documenti aziendali, con l'utente a sola lettura; restituisce i passaggi più vicini con il file di provenienza. Non genera testo: l'unica chiamata al modello è l'embedding della query. Se i documenti non sono indicizzati risponde 409 con l'indicazione di usare «Indicizza i documenti».

## Interfaccia della home

```mermaid
flowchart TB
    H["Home"] --> A["Riquadro «Chiedi qualcosa»<br/>assistente · agente · domande rimaste"]
    H --> B["In bacheca<br/>ultimi avvisi attivi"]
    H --> G["Schede per gruppo (schede a linguetta)<br/>+ ricerca per nome"]
    G --> I["Scheda: icona, nome, descrizione<br/>scintille = usa l'AI · lucchetto = riservata"]
```

Le schede non hanno numeri; l'indirizzo di una funzione è il suo nome breve (`#/voce/anomalie`). La disposizione (schede per gruppo con riquadro «Chiedi qualcosa» e bacheca) è la proposta C tra le tre presentate; è stata scelta dall'autore del progetto dopo aver giudicato caotica la home della 1.0, che mostrava tutte le funzioni insieme.

## Verifica

Nuovi test: 41 unitari (`CommercialCalculatorTest`, `ReorderPlannerTest`, `RevenueOutliersTest`, `LikeForLikeTest`, `BriefingFactsTest`, `NoticeDraftServiceTest`, `DocSearchServiceTest`), 16 di integrazione (`NewFeaturesIT`) e 23 controlli aggiuntivi nello smoke test, eseguiti con un server OpenAI di prova. Non provato con il modello reale: tono e qualità di briefing, commento alle anomalie e bozza di avviso.
