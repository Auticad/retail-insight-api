package io.github.auticad.retailapi.activity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Il registro delle attività: chi ha fatto che cosa e quando. Si scrivono solo azioni che cambiano qualcosa o che aprono l'accesso
 * (accesso riuscito, vendita al banco, cambio di sorgente, importazione, indicizzazione, avvisi). Non si registrano gli accessi
 * falliti, perché il nome utente lo sceglie chi scrive e una tabella aperta a chiunque si riempirebbe a comando; non si registrano
 * password, testo delle domande al chatbot né dati dei clienti. Se la scrittura nel registro fallisce, l'operazione già riuscita
 * non viene annullata: si segnala nel log del server.
 */
@Service
public class ActivityLog {

    public static final String LOGIN = "ACCESSO";
    public static final String SALE = "VENDITA_BANCO";
    public static final String SOURCE = "CAMBIO_SORGENTE";
    public static final String IMPORT = "IMPORT_CSV";
    public static final String INDEX = "INDICIZZAZIONE";
    public static final String NOTICE_PUBLISHED = "AVVISO_PUBBLICATO";
    public static final String NOTICE_DELETED = "AVVISO_ELIMINATO";

    static final int RETENTION_DAYS = 90;
    private static final int MAX_DETAIL = 300;
    private static final Logger log = LoggerFactory.getLogger(ActivityLog.class);
    private static final Map<String, String> LABELS = Map.of(
            LOGIN, "Accesso", SALE, "Vendita al banco", SOURCE, "Cambio di sorgente", IMPORT, "Importazione del CSV",
            INDEX, "Indicizzazione documenti", NOTICE_PUBLISHED, "Avviso pubblicato", NOTICE_DELETED, "Avviso eliminato");

    public record Entry(OffsetDateTime at, String username, String action, String detail) {

        public String label() {
            return LABELS.getOrDefault(action, action);
        }
    }

    private final JdbcClient jdbc;

    public ActivityLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(String username, String action, String detail) {
        try {
            jdbc.sql("INSERT INTO activity_log (username, action, detail) VALUES (:u, :a, :d)")
                    .param("u", truncate(username, 50)).param("a", action).param("d", truncate(oneLine(detail), MAX_DETAIL)).update();
        } catch (DataAccessException e) {
            log.warn("registro attività: scrittura non riuscita per l'azione {}: {}", action, e.getMostSpecificCause().getMessage());
        }
    }

    /** Ogni accesso riuscito registra l'evento e toglie le righe più vecchie di 90 giorni: nessun lavoro di pulizia a parte. */
    @EventListener
    public void onLogin(AuthenticationSuccessEvent event) {
        record(event.getAuthentication().getName(), LOGIN, "");
        try {
            jdbc.sql("DELETE FROM activity_log WHERE at < now() - make_interval(days => :days)").param("days", RETENTION_DAYS).update();
        } catch (DataAccessException e) {
            log.warn("registro attività: pulizia non riuscita: {}", e.getMostSpecificCause().getMessage());
        }
    }

    public List<Entry> latest(int limit) {
        return jdbc.sql("SELECT at, username, action, detail FROM activity_log ORDER BY at DESC, id DESC LIMIT :n").param("n", limit)
                .query((rs, i) -> new Entry(rs.getObject("at", OffsetDateTime.class), rs.getString("username"), rs.getString("action"),
                        rs.getString("detail")))
                .list();
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("[\\r\\n\\t]+", " ").strip();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
