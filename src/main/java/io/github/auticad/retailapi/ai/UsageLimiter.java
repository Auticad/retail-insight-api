package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.config.AppProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Quote giornaliere per utente e categoria («chat», «ai», «index»). Il giorno è quello del fuso Europe/Rome.
 * L'incremento è un solo INSERT ... ON CONFLICT ... WHERE: due richieste contemporanee non possono superare il limite.
 */
@Component
public class UsageLimiter {

    public static final String CHAT = "chat";
    public static final String AI_JOB = "ai";
    public static final String INDEX = "index";

    private final JdbcClient jdbc;
    private final Clock clock;
    private final AppProperties.Limits limits;

    public UsageLimiter(JdbcClient jdbc, Clock clock, AppProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.limits = props.limits();
    }

    public int limitFor(String bucket) {
        return switch (bucket) {
            case CHAT -> limits.chatQuestionsPerDay();
            case AI_JOB -> limits.aiJobsPerDay();
            default -> 5;
        };
    }

    private LocalDate day() {
        return LocalDate.now(clock.withZone(limits.timezone()));
    }

    /** Consuma un'unità; restituisce quante ne restano oggi. */
    public int consume(String username, String bucket) {
        int limit = limitFor(bucket);
        Integer used = jdbc.sql("""
                        INSERT INTO usage_counter (username, bucket, usage_day, used) VALUES (:u, :b, :d, 1)
                        ON CONFLICT (username, bucket, usage_day)
                        DO UPDATE SET used = usage_counter.used + 1 WHERE usage_counter.used < :limit
                        RETURNING used""")
                .param("u", username).param("b", bucket).param("d", day()).param("limit", limit)
                .query(Integer.class).optional().orElse(null);
        if (used == null) {
            throw new QuotaExceededException("Hai raggiunto il limite di " + limit + " richieste al giorno per questa funzione. "
                    + "È un esercizio didattico: il contatore riparte domani (fuso Europe/Rome).", limit);
        }
        return limit - used;
    }

    /** Restituisce l'unità se la richiesta è fallita per colpa del servizio, non dell'utente. */
    public void refund(String username, String bucket) {
        jdbc.sql("UPDATE usage_counter SET used = used - 1 WHERE username = :u AND bucket = :b AND usage_day = :d AND used > 0")
                .param("u", username).param("b", bucket).param("d", day()).update();
    }

    /** Consuma una unità, esegue il lavoro e la restituisce se fallisce: un errore del servizio non deve costare una richiesta. */
    public <T> T job(String username, String bucket, java.util.function.Supplier<T> work) {
        consume(username, bucket);
        try {
            return work.get();
        } catch (RuntimeException e) {
            refund(username, bucket);
            throw e;
        }
    }

    public int remaining(String username, String bucket) {
        int used = jdbc.sql("SELECT used FROM usage_counter WHERE username = :u AND bucket = :b AND usage_day = :d")
                .param("u", username).param("b", bucket).param("d", day())
                .query(Integer.class).optional().orElse(0);
        return Math.max(0, limitFor(bucket) - used);
    }
}
