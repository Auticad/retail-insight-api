-- Bacheca degli avvisi e registro delle attività.
-- Nessuna delle due tabelle è leggibile da agent_ro (V5 concede solo v_sales_enriched e doc_chunks): il chatbot non le vede.

-- Avvisi per tutti gli utenti, pubblicati dagli amministratori. Il testo è semplice (niente Markdown né HTML) e ha una scadenza facoltativa.
CREATE TABLE board_notice (
    id         BIGSERIAL PRIMARY KEY,
    title      VARCHAR(120) NOT NULL,
    body       VARCHAR(600) NOT NULL,
    level      VARCHAR(12)  NOT NULL CHECK (level IN ('INFO', 'IMPORTANTE')),
    author     VARCHAR(50)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_on DATE
);
CREATE INDEX board_notice_created_idx ON board_notice (created_at DESC);

-- Che cosa è successo e chi l'ha fatto: accessi riusciti, vendite al banco, importazioni, indicizzazioni, avvisi.
-- Non contiene password, testo delle domande al chatbot né altri dati personali; l'utente non ha una chiave esterna
-- di proposito, così la riga resta anche se l'account viene cancellato. Le righe oltre 90 giorni vengono tolte a ogni accesso.
CREATE TABLE activity_log (
    id       BIGSERIAL PRIMARY KEY,
    at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    username VARCHAR(50)  NOT NULL,
    action   VARCHAR(30)  NOT NULL,
    detail   VARCHAR(300) NOT NULL DEFAULT ''
);
CREATE INDEX activity_log_at_idx ON activity_log (at DESC);
