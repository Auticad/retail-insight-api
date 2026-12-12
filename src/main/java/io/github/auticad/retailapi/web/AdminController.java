package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.activity.ActivityLog;
import io.github.auticad.retailapi.web.ResultView.Column;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Registro delle attività: chi ha fatto che cosa tra le operazioni sensibili. Solo amministratori. */
@RestController
@RequestMapping("/api/admin")
@Validated
public class AdminController {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Europe/Rome"));

    private final ActivityLog activity;

    public AdminController(ActivityLog activity) {
        this.activity = activity;
    }

    @GetMapping("/activity")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView activity(@RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ActivityLog.Entry e : activity.latest(limit)) {
            rows.add(ResultView.row("at", WHEN.format(e.at()), "user", e.username(), "action", e.label(), "detail", e.detail()));
        }
        return ResultView.table("Ultime attività", List.of(Column.text("at", "Quando"), Column.text("user", "Utente"),
                Column.text("action", "Azione"), Column.text("detail", "Dettaglio")), rows,
                "Si registrano accessi riusciti e operazioni sensibili; non gli accessi falliti, le domande al chatbot o le password. Le righe oltre 90 giorni vengono eliminate.");
    }
}
