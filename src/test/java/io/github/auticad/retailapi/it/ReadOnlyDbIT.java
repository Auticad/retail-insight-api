package io.github.auticad.retailapi.it;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * L'ultima difesa del chatbot sono i permessi del database, non il codice: l'utente agent_ro legge la vista delle vendite
 * e i frammenti dei documenti, e nient'altro. Se qualcuno allargasse i GRANT per sbaglio, questi test falliscono.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class ReadOnlyDbIT extends AbstractIT {

    @Autowired
    @Qualifier("readOnly")
    JdbcClient readOnly;

    @Test
    void canReadTheSalesViewAndTheDocumentChunks() {
        assertThat(readOnly.sql("SELECT count(*) FROM v_sales_enriched").query(Long.class).single()).isNotNegative();
        assertThat(readOnly.sql("SELECT count(*) FROM doc_chunks").query(Long.class).single()).isNotNegative();
    }

    @Test
    void cannotReadUsersQuotasOrConversations() {
        for (String table : new String[]{"app_user", "usage_counter", "chat_conversation", "agent_memory", "spring_ai_chat_memory", "sales", "products", "stores", "categories", "board_notice", "activity_log", "flyway_schema_history"}) {
            assertThatThrownBy(() -> readOnly.sql("SELECT * FROM " + table).query().listOfRows())
                    .as("agent_ro non deve leggere " + table).rootCause().hasMessageContaining("permission denied");
        }
    }

    @Test
    void cannotWriteAnything() {
        assertThatThrownBy(() -> readOnly.sql("INSERT INTO sales (sale_date, store_id, sku, quantity, unit_price) VALUES (now(), 'S1', 'GI-06', 1, 1)").update())
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> readOnly.sql("DELETE FROM doc_chunks").update()).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> readOnly.sql("UPDATE app_user SET role = 'ADMIN'").update()).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> readOnly.sql("DROP TABLE doc_chunks").update()).isInstanceOf(Exception.class);
    }
}
