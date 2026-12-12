package io.github.auticad.retailapi.security;

import io.github.auticad.retailapi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Blocco temporaneo dell'account dopo troppi tentativi falliti: rende inutile indovinare la password a forza di prove.
 * Il contatore sta nel database, quindi sopravvive al riavvio e vale anche con più istanze.
 */
@Service
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);

    private final JdbcClient jdbc;
    private final Clock clock;
    private final AppProperties.Security config;

    public LoginAttemptService(JdbcClient jdbc, Clock clock, AppProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.config = props.security();
    }

    @EventListener
    public void onFailure(AuthenticationFailureBadCredentialsEvent event) {
        String username = String.valueOf(event.getAuthentication().getName());
        OffsetDateTime lockUntil = OffsetDateTime.now(clock).plusMinutes(config.lockMinutes());
        // un solo UPDATE: incrementa e, se si supera la soglia, blocca; nessuna corsa tra richieste parallele
        int changed = jdbc.sql("""
                UPDATE app_user
                SET failed_attempts = failed_attempts + 1,
                    locked_until = CASE WHEN failed_attempts + 1 >= :max THEN :until ELSE locked_until END
                WHERE username = :u
                """)
                .param("max", config.maxFailedAttempts())
                .param("until", lockUntil)
                .param("u", username)
                .update();
        if (changed > 0) {
            log.warn("accesso fallito per l'utente '{}'", sanitize(username));
        }
    }

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        jdbc.sql("UPDATE app_user SET failed_attempts = 0, locked_until = NULL, last_login_at = :now WHERE username = :u")
                .param("now", OffsetDateTime.now(clock))
                .param("u", event.getAuthentication().getName())
                .update();
    }

    /** Il nome arriva dall'esterno: niente righe di log spezzate da un a-capo inserito apposta. */
    private static String sanitize(String s) {
        return s.replaceAll("[\\r\\n\\t]", "_");
    }
}
