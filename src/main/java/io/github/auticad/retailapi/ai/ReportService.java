package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.data.AnalyticsRepository;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.service.MonthOverMonth;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Voci 16 e 18: commento e report mensile. I numeri sono calcolati dal database e dal codice (KpiSnapshot):
 * il modello li riceve già pronti, li racconta, e ogni cifra che scrive viene verificata dal NumberGuard.
 */
@Service
public class ReportService {

    public record Commentary(YearMonth month, KpiSnapshot snapshot, KpiComment comment, List<String> warnings) {
    }

    public record Report(YearMonth month, KpiSnapshot snapshot, String markdown, List<String> warnings) {
    }

    private final ModelGateway gateway;
    private final UsageLimiter limiter;
    private final AnalyticsRepository analytics;
    private final SalesStore store;

    public ReportService(ModelGateway gateway, UsageLimiter limiter, AnalyticsRepository analytics, SalesStore store) {
        this.gateway = gateway;
        this.limiter = limiter;
        this.analytics = analytics;
        this.store = store;
    }

    public Commentary comment(String username, YearMonth requested) {
        return job(username, () -> {
            KpiSnapshot snap = snapshot(requested);
            List<Message> messages = new ArrayList<>(List.of(new SystemMessage(Prompts.load("kpi-commentary")),
                    new UserMessage("<kpi>\n" + snap.table() + "</kpi>")));
            KpiComment c = gateway.structured(messages, KpiComment.class);
            List<String> problems = check(c, snap);
            if (!problems.isEmpty()) {
                messages.add(new UserMessage("Correzione: " + String.join(" ", problems) + " Riscrivi rispettando le regole."));
                c = gateway.structured(messages, KpiComment.class);
                problems = check(c, snap);
            }
            KpiComment clean = new KpiComment(MarkdownSanitizer.clean(c.sintesi()), c.tendenza() == null ? "" : c.tendenza().strip().toLowerCase(),
                    c.daVerificare() == null ? List.of() : c.daVerificare().stream().map(MarkdownSanitizer::clean).limit(2).toList());
            return new Commentary(snap.month(), snap, clean,
                    problems.isEmpty() ? List.of() : List.of("Da verificare a mano: " + String.join(" ", problems)));
        });
    }

    public Report monthly(String username, YearMonth requested) {
        return job(username, () -> {
            KpiSnapshot snap = snapshot(requested);
            List<Message> messages = new ArrayList<>(List.of(new SystemMessage(Prompts.load("monthly-report")),
                    new UserMessage("<kpi>\n" + snap.table() + "</kpi>")));
            String text = gateway.text(messages);
            List<String> bad = NumberGuard.unsupported(text, snap.numbers(), snap.percentages());
            if (!bad.isEmpty()) {
                messages.add(new org.springframework.ai.chat.messages.AssistantMessage(text));
                messages.add(new UserMessage("Correzione: i numeri " + String.join(", ", bad)
                        + " non sono nella tabella. Riscrivi usando solo i numeri della tabella."));
                text = gateway.text(messages);
                bad = NumberGuard.unsupported(text, snap.numbers(), snap.percentages());
            }
            return new Report(snap.month(), snap, MarkdownSanitizer.clean(text),
                    bad.isEmpty() ? List.of() : List.of("Numeri non presenti nei dati (verifica a mano): " + String.join(", ", bad)));
        });
    }

    private List<String> check(KpiComment c, KpiSnapshot snap) {
        List<String> problems = new ArrayList<>();
        if (c.sintesi() == null || c.sintesi().isBlank()) {
            problems.add("La sintesi è vuota.");
            return problems;
        }
        if (c.tendenza() == null || !KpiComment.TENDENZE.contains(c.tendenza().strip().toLowerCase())) {
            problems.add("La tendenza deve essere una tra crescita, stabile, calo.");
        }
        String all = c.sintesi() + "\n" + (c.daVerificare() == null ? "" : String.join("\n", c.daVerificare()));
        List<String> bad = NumberGuard.unsupported(all, snap.numbers(), snap.percentages());
        if (!bad.isEmpty()) {
            problems.add("I numeri " + String.join(", ", bad) + " non sono nella tabella.");
        }
        return problems;
    }

    /** Snapshot dal database; se il mese non è indicato si usa l'ultimo disponibile. */
    private KpiSnapshot snapshot(YearMonth requested) {
        List<MonthOverMonth> history = analytics.monthOverMonth();
        if (history.isEmpty()) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Il database delle vendite è vuoto: usa «Importa il CSV nel database» prima di chiedere un commento.");
        }
        YearMonth month = requested != null ? requested
                : history.stream().map(m -> YearMonth.from(m.month())).max(Comparator.naturalOrder()).orElseThrow();
        Map<String, String> names = new HashMap<>();
        for (Store s : store.stores().findAll()) {
            names.put(s.getId(), s.getCity());
        }
        try {
            return KpiSnapshot.of(history, month, names);
        } catch (IllegalArgumentException e) {
            throw io.github.auticad.retailapi.web.ApiException.badRequest(e.getMessage());
        }
    }

    /** Consuma una unità di quota, la restituisce se il servizio AI fallisce. */
    private <T> T job(String username, java.util.function.Supplier<T> work) {
        limiter.consume(username, UsageLimiter.AI_JOB);
        try {
            return work.get();
        } catch (RuntimeException e) {
            limiter.refund(username, UsageLimiter.AI_JOB);
            throw e;
        }
    }

    static String joinBullets(List<String> items) {
        return items.stream().map(i -> "- " + i).collect(Collectors.joining("\n"));
    }
}
