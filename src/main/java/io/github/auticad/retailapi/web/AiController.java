package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.ai.KpiComment;
import io.github.auticad.retailapi.ai.ReportService;
import io.github.auticad.retailapi.ai.ReviewService;
import io.github.auticad.retailapi.domain.exception.DataImportException;
import io.github.auticad.retailapi.rag.DocIndexer;
import io.github.auticad.retailapi.web.ResultView.Column;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Voci 16, 17, 18 e 20: le funzioni che richiedono il modello OpenAI. Ogni richiesta consuma quota (30 al giorno per utente). */
@RestController
@RequestMapping("/api")
public class AiController {

    public record MonthRequest(String month) {
    }

    public record ReviewRequest(String store) {
    }

    private final ReportService reports;
    private final ReviewService reviews;
    private final DocIndexer indexer;

    public AiController(ReportService reports, ReviewService reviews, DocIndexer indexer) {
        this.reports = reports;
        this.reviews = reviews;
        this.indexer = indexer;
    }

    @PostMapping("/ai/kpi-comment")
    public ResultView kpiComment(@RequestBody MonthRequest request, Authentication auth) {
        ReportService.Commentary c = reports.comment(auth.getName(), month(request.month()));
        KpiComment k = c.comment();
        String md = "**Tendenza:** " + k.tendenza() + "\n\n" + k.sintesi()
                + (k.daVerificare().isEmpty() ? "" : "\n\n**Da verificare**\n\n"
                + String.join("\n", k.daVerificare().stream().map(x -> "- " + x).toList()))
                + "\n\n---\n\n```\n" + c.snapshot().table() + "```";
        return ResultView.markdown("Commento ai KPI di " + io.github.auticad.retailapi.ai.KpiSnapshot.label(c.month()), md,
                Map.of("tendenza", k.tendenza()), notes(c.warnings(), "Commento generato da un modello: le cifre sono controllate, l'interpretazione no."));
    }

    @PostMapping("/ai/monthly-report")
    public ResultView monthly(@RequestBody MonthRequest request, Authentication auth) {
        ReportService.Report r = reports.monthly(auth.getName(), month(request.month()));
        return ResultView.markdown("Report mensile di " + io.github.auticad.retailapi.ai.KpiSnapshot.label(r.month()), r.markdown(),
                Map.of(), notes(r.warnings(), "Testo generato da un modello a partire da dati già calcolati."));
    }

    @PostMapping("/ai/reviews")
    public ResultView reviews(@RequestBody ReviewRequest request, Authentication auth) throws DataImportException {
        ReviewService.Result r = reviews.classify(auth.getName(), request.store());
        List<Map<String, Object>> rows = new ArrayList<>();
        r.matrix().forEach((cat, m) -> rows.add(ResultView.row("category", cat, "pos", m.get("positivo"), "neu", m.get("neutro"), "neg", m.get("negativo"),
                "total", m.values().stream().mapToInt(Integer::intValue).sum())));
        List<String> notes = new ArrayList<>();
        notes.add(r.total() + " recensioni lette, " + (r.total() - r.unclassified()) + " classificate"
                + (r.unclassified() > 0 ? " (" + r.unclassified() + " non classificate: risposta del modello non valida)." : "."));
        r.negativeSamples().forEach(s -> notes.add("Negativa: " + s));
        return ResultView.table("Recensioni per categoria e sentiment", List.of(Column.text("category", "Categoria"),
                Column.integer("pos", "Positivo"), Column.integer("neu", "Neutro"), Column.integer("neg", "Negativo"),
                Column.integer("total", "Totale")), rows, notes.toArray(String[]::new));
    }

    /** Voce 20 */
    @PostMapping("/docs/index")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView index(Authentication auth) throws IOException {
        DocIndexer.Outcome o = indexer.index(auth.getName());
        List<String> notes = new ArrayList<>();
        o.rejected().forEach(x -> notes.add("Frammento scartato dal controllo di sicurezza: " + x));
        return ResultView.pairs("Indicizzazione completata", List.of(
                ResultView.Pair.integer("File letti", o.files()), ResultView.Pair.integer("Frammenti indicizzati", o.indexed()),
                ResultView.Pair.integer("Frammenti scartati", o.rejected().size()), ResultView.Pair.integer("Frammenti nell'indice", indexer.count())),
                notes.toArray(String[]::new));
    }

    private static YearMonth month(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return YearMonth.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Mese non valido: usa il formato AAAA-MM, per esempio 2026-11.");
        }
    }

    private static String[] notes(List<String> warnings, String fixed) {
        List<String> all = new ArrayList<>(warnings);
        all.add(fixed);
        return all.toArray(String[]::new);
    }
}
