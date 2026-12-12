package io.github.auticad.retailapi.board;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

/**
 * La bacheca degli avvisi: testo semplice, un livello (INFO o IMPORTANTE) e una scadenza facoltativa. Leggono tutti gli utenti,
 * pubblicano ed eliminano gli amministratori (il controllo è sul controller). Il testo non è HTML né Markdown: il browser lo
 * mostra come testo, quindi non può eseguire nulla, e il chatbot non legge questa tabella (non è concessa a agent_ro).
 */
@Service
public class NoticeBoard {

    public static final Set<String> LEVELS = Set.of("INFO", "IMPORTANTE");
    public static final int MAX_TITLE = 120;
    public static final int MAX_BODY = 600;
    private static final int MAX_DAYS_AHEAD = 365;

    public record Notice(long id, String title, String body, String level, String author, OffsetDateTime createdAt, LocalDate expiresOn) {
    }

    private final JdbcClient jdbc;

    public NoticeBoard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Gli avvisi non scaduti, gli importanti per primi e poi i più recenti. */
    public List<Notice> active(LocalDate today, int limit) {
        return jdbc.sql("""
                        SELECT id, title, body, level, author, created_at, expires_on FROM board_notice
                        WHERE expires_on IS NULL OR expires_on >= :today
                        ORDER BY (level = 'IMPORTANTE') DESC, created_at DESC, id DESC LIMIT :n""")
                .param("today", today).param("n", limit)
                .query((rs, i) -> new Notice(rs.getLong("id"), rs.getString("title"), rs.getString("body"), rs.getString("level"),
                        rs.getString("author"), rs.getObject("created_at", OffsetDateTime.class), rs.getObject("expires_on", LocalDate.class)))
                .list();
    }

    /**
     * @throws IllegalArgumentException se un campo non rispetta i limiti (diventa una risposta 400)
     */
    public Notice publish(String author, String title, String body, String level, LocalDate expiresOn, LocalDate today) {
        String t = clean(title);
        String b = clean(body);
        if (t.length() < 3 || t.length() > MAX_TITLE) {
            throw new IllegalArgumentException("il titolo deve avere da 3 a " + MAX_TITLE + " caratteri");
        }
        if (b.length() < 3 || b.length() > MAX_BODY) {
            throw new IllegalArgumentException("il testo deve avere da 3 a " + MAX_BODY + " caratteri");
        }
        if (level == null || !LEVELS.contains(level)) {
            throw new IllegalArgumentException("il livello deve essere INFO oppure IMPORTANTE");
        }
        if (expiresOn != null && (expiresOn.isBefore(today) || expiresOn.isAfter(today.plusDays(MAX_DAYS_AHEAD)))) {
            throw new IllegalArgumentException("la scadenza deve essere tra oggi e un anno da oggi");
        }
        return jdbc.sql("""
                        INSERT INTO board_notice (title, body, level, author, expires_on) VALUES (:t, :b, :l, :a, :e)
                        RETURNING id, title, body, level, author, created_at, expires_on""")
                .param("t", t).param("b", b).param("l", level).param("a", author).param("e", expiresOn)
                .query((rs, i) -> new Notice(rs.getLong("id"), rs.getString("title"), rs.getString("body"), rs.getString("level"),
                        rs.getString("author"), rs.getObject("created_at", OffsetDateTime.class), rs.getObject("expires_on", LocalDate.class)))
                .single();
    }

    /** @return il titolo dell'avviso eliminato, o null se l'identificativo non esiste */
    public String delete(long id) {
        return jdbc.sql("DELETE FROM board_notice WHERE id = :id RETURNING title").param("id", id).query(String.class).optional().orElse(null);
    }

    /** Toglie i caratteri di controllo (a capo compresi, tranne lo spazio) e gli spazi ai bordi: titolo e testo sono su una riga. */
    static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\p{Cntrl}+", " ").replaceAll("\\s{2,}", " ").strip();
    }
}
