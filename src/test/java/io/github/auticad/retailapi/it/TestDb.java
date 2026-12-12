package io.github.auticad.retailapi.it;

import org.springframework.test.context.DynamicPropertyRegistry;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * I test di integrazione usano un PostgreSQL con pgvector indicato da TEST_DB_URL (utente proprietario TEST_DB_USER / TEST_DB_PASSWORD).
 * Senza TEST_DB_URL i test vengono saltati. Prima di ogni esecuzione lo schema viene azzerato: per questo il nome del database
 * DEVE contenere «test», altrimenti i test si rifiutano di partire (mai puntarli al database vero).
 */
final class TestDb {

    static final String AGENT_PASSWORD = "Agent-test-pw-123";
    static final String ADMIN_PASSWORD = "Admin-test-pw-1234";
    static final String USER_PASSWORD = "Mario-test-pw-1234";
    private static boolean reset;

    private TestDb() {
    }

    static String url() {
        return System.getenv("TEST_DB_URL");
    }

    static boolean available() {
        return url() != null && !url().isBlank();
    }

    static synchronized void register(DynamicPropertyRegistry r) {
        String url = url();
        String name = url.substring(url.lastIndexOf('/') + 1).split("\\?")[0];
        if (!name.toLowerCase().contains("test")) {
            throw new IllegalStateException("TEST_DB_URL deve puntare a un database con «test» nel nome (trovato «" + name + "»): lo schema viene azzerato");
        }
        String user = env("TEST_DB_USER", "retail");
        String password = env("TEST_DB_PASSWORD", "retail");
        if (!reset) {
            try (Connection c = DriverManager.getConnection(url, user, password); Statement s = c.createStatement()) {
                s.execute("DROP SCHEMA public CASCADE");
                s.execute("CREATE SCHEMA public");
            } catch (SQLException e) {
                throw new IllegalStateException("impossibile preparare il database di test", e);
            }
            reset = true;
        }
        r.add("spring.datasource.url", () -> url);
        r.add("spring.datasource.username", () -> user);
        r.add("spring.datasource.password", () -> password);
        r.add("app.read-only-datasource.url", () -> url);
        r.add("app.read-only-datasource.username", () -> "agent_ro");
        r.add("app.read-only-datasource.password", () -> AGENT_PASSWORD);
        r.add("spring.flyway.placeholders.agentPassword", () -> AGENT_PASSWORD);
        r.add("app.bootstrap.admin-password", () -> ADMIN_PASSWORD);
        r.add("app.bootstrap.user-username", () -> "mario");
        r.add("app.bootstrap.user-password", () -> USER_PASSWORD);
        r.add("spring.ai.openai.api-key", () -> "test-key");
        r.add("app.rag.min-score", () -> "0.05");
        r.add("server.servlet.session.cookie.secure", () -> "false");
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? def : v;
    }
}
