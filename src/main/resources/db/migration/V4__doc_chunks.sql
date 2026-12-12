-- Frammenti dei documenti aziendali e vettori (RAG). Struttura richiesta dal PgVectorStore di Spring AI.
-- 1536 dimensioni = text-embedding-3-small di OpenAI. Cambiando modello di embedding il numero cambia
-- e vanno rifatti tutti i vettori: serve una nuova migrazione, non la modifica di questa.
CREATE TABLE doc_chunks (
    id        UUID PRIMARY KEY,
    content   TEXT,
    metadata  JSON,
    embedding vector(1536)
);
CREATE INDEX doc_chunks_embedding_idx ON doc_chunks USING hnsw (embedding vector_cosine_ops);
