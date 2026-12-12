package io.github.auticad.retailapi.it;

import io.github.auticad.retailapi.ai.ModelGateway;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base dei test di integrazione: applicazione completa su PostgreSQL reale (con pgvector e le migrazioni Flyway vere),
 * ma con il modello OpenAI sostituito: {@link ModelGateway} è un mock e gli embedding sono deterministici. Nessuna rete.
 * Tutte le sottoclassi condividono lo stesso contesto Spring, quindi l'avvio costa una volta sola.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AbstractIT.Embeddings.class)
abstract class AbstractIT {

    @TestConfiguration
    static class Embeddings {
        @Bean
        @Primary
        EmbeddingModel embeddingModel() {
            return new HashEmbeddingModel();
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        if (TestDb.available()) {
            TestDb.register(registry);
        }
    }

    @MockitoBean
    ModelGateway gateway;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    PasswordEncoder encoder;

    /** Crea (se serve) un utente di prova con ruolo USER, per i test che consumano quota o bloccano l'account. */
    void ensureUser(String username, String password) {
        jdbc.sql("INSERT INTO app_user (username, password_hash, role) VALUES (:u, :h, 'USER') ON CONFLICT (username) DO NOTHING")
                .param("u", username).param("h", encoder.encode(password)).update();
    }
}
