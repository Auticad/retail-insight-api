-- Utente del database di SOLA LETTURA per il chatbot e per la ricerca nei documenti.
-- Gli strumenti AI scelgono da soli quali query eseguire: i permessi del database sono l'ultima difesa.
-- agent_ro legge la vista dei dati di vendita e i frammenti dei documenti; nient'altro (non gli utenti, non le quote).
-- La password arriva dalla variabile AGENT_DB_PASSWORD tramite il segnaposto Flyway; la password non deve contenere apici (') né il simbolo $: lo dice .env.example.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'agent_ro') THEN
        EXECUTE format('CREATE ROLE agent_ro LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', '${agentPassword}');
    ELSE
        EXECUTE format('ALTER ROLE agent_ro PASSWORD %L', '${agentPassword}');
    END IF;
END
$$;

DO $$
BEGIN
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO agent_ro', current_database());
END
$$;
GRANT USAGE ON SCHEMA public TO agent_ro;
GRANT SELECT ON v_sales_enriched TO agent_ro;
GRANT SELECT ON doc_chunks TO agent_ro;
