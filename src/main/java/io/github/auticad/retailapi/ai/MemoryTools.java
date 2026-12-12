package io.github.auticad.retailapi.ai;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Memoria a lungo termine dell'agente (voce 19): preferenze dell'utente, per utente, con un tetto di 20 voci da 300 caratteri.
 * È l'unica scrittura che il chatbot può fare, e sta in una tabella sua; l'utente la può leggere e cancellare dall'interfaccia.
 */
public class MemoryTools {

    static final int MAX_ENTRIES = 20;
    static final int MAX_VALUE = 300;

    private final JdbcClient jdbc;
    private final String username;

    public MemoryTools(JdbcClient jdbc, String username) {
        this.jdbc = jdbc;
        this.username = username;
    }

    @Tool(description = "Ricorda una preferenza stabile dell'utente (per esempio il formato dei report). "
            + "Usala solo se l'utente chiede esplicitamente di ricordare qualcosa.")
    public String remember(@ToolParam(description = "nome breve della preferenza, per esempio formato_report") String key,
                           @ToolParam(description = "valore, massimo 300 caratteri") String value) {
        if (key == null || key.isBlank() || value == null || value.isBlank()) {
            return "ERRORE: chiave e valore sono obbligatori.";
        }
        String k = key.strip().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        k = k.substring(0, Math.min(k.length(), 100));
        String v = value.strip();
        if (v.length() > MAX_VALUE) {
            return "ERRORE: valore troppo lungo (massimo " + MAX_VALUE + " caratteri).";
        }
        int count = jdbc.sql("SELECT count(*) FROM agent_memory WHERE username = :u AND mem_key <> :k")
                .param("u", username).param("k", k).query(Integer.class).single();
        if (count >= MAX_ENTRIES) {
            return "ERRORE: memoria piena (" + MAX_ENTRIES + " voci). Chiedi all'utente di cancellarne qualcuna.";
        }
        jdbc.sql("""
                INSERT INTO agent_memory (username, mem_key, mem_value, updated_at, expires_at)
                VALUES (:u, :k, :v, now(), now() + interval '90 days')
                ON CONFLICT (username, mem_key) DO UPDATE SET mem_value = :v, updated_at = now(), expires_at = now() + interval '90 days'""")
                .param("u", username).param("k", k).param("v", v).update();
        return "Memorizzato: " + k + ".";
    }

    @Tool(description = "Elenca le preferenze che l'utente ha chiesto di ricordare.")
    public String recall() {
        List<String> rows = jdbc.sql("SELECT mem_key, mem_value FROM agent_memory WHERE username = :u AND (expires_at IS NULL OR expires_at > now()) ORDER BY mem_key")
                .param("u", username).query((rs, n) -> rs.getString(1) + ": " + rs.getString(2)).list();
        return rows.isEmpty() ? "Nessuna preferenza memorizzata." : rows.stream().collect(Collectors.joining("\n"));
    }
}
