package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.activity.ActivityLog;
import io.github.auticad.retailapi.board.NoticeBoard;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.web.ResultView.Column;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Bacheca degli avvisi: tutti leggono, solo gli amministratori pubblicano ed eliminano. Il testo è sempre mostrato come testo semplice. */
@RestController
@RequestMapping("/api/board")
public class BoardController {

    public record NoticeRequest(String title, String body, String level, LocalDate expiresOn) {
    }

    private final NoticeBoard board;
    private final ActivityLog activity;
    private final SalesStore store;

    public BoardController(NoticeBoard board, ActivityLog activity, SalesStore store) {
        this.board = board;
        this.activity = activity;
        this.store = store;
    }

    /** Elenco grezzo per il riquadro della home. */
    @GetMapping("/latest")
    public List<NoticeBoard.Notice> latest() {
        return board.active(store.today(), 3);
    }

    @GetMapping
    public ResultView list() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (NoticeBoard.Notice n : board.active(store.today(), 50)) {
            rows.add(ResultView.row("id", n.id(), "level", n.level().equals("IMPORTANTE") ? "Importante" : "Info", "title", n.title(), "body", n.body(),
                    "author", n.author(), "date", n.createdAt().toLocalDate().toString(),
                    "expires", n.expiresOn() == null ? "" : n.expiresOn().toString()));
        }
        return ResultView.table("Avvisi in bacheca", List.of(Column.integer("id", "Codice"), Column.text("level", "Livello"), Column.text("title", "Titolo"),
                Column.text("body", "Testo"), Column.text("author", "Autore"), Column.text("date", "Data"), Column.text("expires", "Scade il")), rows,
                rows.isEmpty() ? "Nessun avviso attivo." : "Gli avvisi scaduti non compaiono. Per eliminarne uno serve il codice (solo amministratori).");
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView publish(@RequestBody NoticeRequest request, Authentication auth) {
        NoticeBoard.Notice n = board.publish(auth.getName(), request.title(), request.body(),
                request.level() == null || request.level().isBlank() ? "INFO" : request.level(), request.expiresOn(), store.today());
        activity.record(auth.getName(), ActivityLog.NOTICE_PUBLISHED, "n. " + n.id() + ": " + n.title());
        return ResultView.pairs("Avviso pubblicato", List.of(ResultView.Pair.integer("Codice", n.id()), ResultView.Pair.text("Titolo", n.title()),
                ResultView.Pair.text("Livello", n.level()), ResultView.Pair.text("Scade il", n.expiresOn() == null ? "non scade" : n.expiresOn().toString())));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView delete(@PathVariable long id, Authentication auth) {
        String title = board.delete(id);
        if (title == null) {
            throw ApiException.notFound("Nessun avviso con codice " + id);
        }
        activity.record(auth.getName(), ActivityLog.NOTICE_DELETED, "n. " + id + ": " + title);
        return ResultView.pairs("Avviso eliminato", List.of(ResultView.Pair.integer("Codice", id), ResultView.Pair.text("Titolo", title)));
    }
}
