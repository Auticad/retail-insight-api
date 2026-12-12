package io.github.auticad.retailapi.security;

import io.github.auticad.retailapi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Crea gli utenti iniziali dalle variabili d'ambiente APP_ADMIN_* e APP_USER_*, solo se non esistono già.
 * La password in chiaro vive solo nella variabile d'ambiente: nel database finisce l'hash, nel repository non c'è nulla.
 */
@Component
@Order(1)
public class UserBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserBootstrap.class);
    static final int MIN_PASSWORD_CHARS = 12;

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final AppProperties.Bootstrap config;

    public UserBootstrap(JdbcClient jdbc, PasswordEncoder encoder, AppProperties props) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.config = props.bootstrap();
    }

    @Override
    public void run(ApplicationArguments args) {
        create(config.adminUsername(), config.adminPassword(), "ADMIN");
        create(config.userUsername(), config.userPassword(), "USER");
        Integer count = jdbc.sql("SELECT count(*) FROM app_user").query(Integer.class).single();
        if (count == 0) {
            log.warn("Nessun utente nel database: imposta APP_ADMIN_USERNAME e APP_ADMIN_PASSWORD (almeno {} caratteri) e riavvia.",
                    MIN_PASSWORD_CHARS);
        }
    }

    private void create(String username, String password, String role) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return;
        }
        String name = username.strip();
        if (!name.matches("[A-Za-z0-9._-]{3,50}")) {
            throw new IllegalStateException("nome utente non valido per " + role + ": 3-50 caratteri tra lettere, cifre, punto, trattino e underscore");
        }
        if (password.length() < MIN_PASSWORD_CHARS) {
            throw new IllegalStateException("la password di " + role + " ha meno di " + MIN_PASSWORD_CHARS + " caratteri");
        }
        int inserted = jdbc.sql("""
                INSERT INTO app_user (username, password_hash, role) VALUES (:u, :h, :r)
                ON CONFLICT (username) DO NOTHING
                """)
                .param("u", name).param("h", encoder.encode(password)).param("r", role)
                .update();
        if (inserted > 0) {
            log.info("Utente '{}' ({}) creato.", name, role);
        }
    }
}
