-- Tabelle dell'applicazione: utenti, quote giornaliere, conversazioni, memoria.

-- Utenti. La password è sempre un hash (BCrypt con prefisso {bcrypt}); il testo in chiaro non viene mai salvato.
CREATE TABLE app_user (
    username        VARCHAR(50)  PRIMARY KEY,
    password_hash   VARCHAR(100) NOT NULL,
    role            VARCHAR(10)  NOT NULL CHECK (role IN ('ADMIN', 'USER')),
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_attempts INTEGER      NOT NULL DEFAULT 0,
    locked_until    TIMESTAMPTZ,
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Quote: una riga per utente, categoria e giorno. L'incremento è atomico (vedi UsageLimiter).
CREATE TABLE usage_counter (
    username  VARCHAR(50) NOT NULL REFERENCES app_user (username) ON DELETE CASCADE,
    bucket    VARCHAR(20) NOT NULL,
    usage_day DATE        NOT NULL,
    used      INTEGER     NOT NULL CHECK (used >= 0),
    PRIMARY KEY (username, bucket, usage_day)
);

-- Ogni conversazione appartiene a un utente: indovinare l'identificativo di un altro non basta per leggerla.
CREATE TABLE chat_conversation (
    id         UUID PRIMARY KEY,
    username   VARCHAR(50) NOT NULL REFERENCES app_user (username) ON DELETE CASCADE,
    mode       VARCHAR(10) NOT NULL CHECK (mode IN ('AGENT', 'ASSISTANT')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Memoria della conversazione (schema richiesto da JdbcChatMemoryRepository di Spring AI).
CREATE TABLE spring_ai_chat_memory (
    conversation_id VARCHAR(36) NOT NULL,
    content         TEXT        NOT NULL,
    type            VARCHAR(10) NOT NULL CHECK (type IN ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL')),
    "timestamp"     TIMESTAMP   NOT NULL,
    sequence_id     BIGINT      NOT NULL
);
CREATE INDEX spring_ai_chat_memory_conversation_id_timestamp_idx ON spring_ai_chat_memory (conversation_id, "timestamp");
CREATE INDEX spring_ai_chat_memory_conversation_id_sequence_id_idx ON spring_ai_chat_memory (conversation_id, sequence_id);

-- Memoria a lungo termine dell'agente (voce 19): preferenze per utente, con scadenza e cancellabili.
CREATE TABLE agent_memory (
    username   VARCHAR(50)  NOT NULL REFERENCES app_user (username) ON DELETE CASCADE,
    mem_key    VARCHAR(100) NOT NULL,
    mem_value  TEXT         NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ,
    PRIMARY KEY (username, mem_key)
);
