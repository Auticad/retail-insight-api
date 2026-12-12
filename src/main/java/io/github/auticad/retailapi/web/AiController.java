package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.activity.ActivityLog;
import io.github.auticad.retailapi.ai.BriefingService;
import io.github.auticad.retailapi.ai.DocSearchService;
import io.github.auticad.retailapi.ai.KpiComment;
import io.github.auticad.retailapi.ai.NoticeDraftService;
import io.github.auticad.retailapi.ai.OutlierService;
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

import io.github.auticad.retailapi.ai.BriefingFacts;

import java.io.IOException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Le funzioni che richiedono il modello OpenAI: commento KPI, recensioni, report mensile, briefing, anomalie, ricerca nei documenti,
 * bozza di avviso e indicizzazione. Ogni richiesta consuma quota (30 al giorno per utente; 5 per l'indicizzazione).
 */
@RestController
@RequestMapping("/api")
public class AiController {

    public record MonthRequest(String month) {
    }

    public record ReviewRequest(String store) {
    }

    private final ReportService reports;
    private final ReviewService reviews;
    public record DaysRequest(Integer days) {
    }

    public record QueryRequest(String query) {
    }

    public record TopicRequest(String topic) {
    }

    private final DocIndexer indexer;
    private final BriefingService briefing;
    private final OutlierService outliers;
    private final DocSearchService docSearch;
    private final NoticeDraftService noticeDraft;
    private final ActivityLog activity;

    public AiController(ReportService reports, ReviewService reviews, DocIndexer indexer, BriefingService briefing, OutlierService outliers,
                        DocSearchService docSearch, NoticeDraftService noticeDraft, ActivityLog activity) {
        this.reports = reports;
        this.reviews = reviews;
        this.indexer = indexer;
        this.briefing = briefing;
        this.outliers = outliers;
        this.docSearch = docSearch;
        this.noticeDraft = noticeDraft;
        this.activity = activity;
    }

    @PostMapping("/ai/briefing")
    public ResultView briefing(Authentication auth) {
        BriefingService.Briefing b = briefing.briefing(auth.getName());
        BriefingFacts f = b.facts();
        return ResultView.markdown("Briefing di " + BriefingFacts.weekday(f.day()) + " " + f.day(), b.markdown(), Map.of(),
                notes(b.warnings(), "Testo generato da un modello a partire da dati già calcolati: le cifre sono controllate, l'interpretazione no."));
    }

    @PostMapping("/ai/outliers")
    public ResultView outliers(@RequestBody(required = false) DaysRequest request, Authentication auth) {
        int days = request == null || request.days() == null ? 30 : request.days();
        if (days < 7 || days > 90) {
            throw ApiException.badRequest("days deve essere tra 7 e 90");
        }
        OutlierService.Result r = outliers.comment(auth.getName(), days);
        String md = "**Commento**\n\n" + r.comment() + "\n\n---\n\n```\n" + r.table() + "```";
        return ResultView.markdown("Anomalie di incasso dal " + r.from() + " al " + r.to(), md, Map.of("anomalie", r.outliers().size()),
                notes(r.warnings(), r.outliers().size() + " anomalie su " + r.examinedStoreDays() + " giorni-negozio esaminati.",
                        "Il rilevamento è statistico; il modello commenta soltanto i casi più forti e non ne indica le cause."));
    }

    @PostMapping("/ai/doc-search")
    public ResultView docSearch(@RequestBody QueryRequest request, Authentication auth) {
        List<DocSearchService.Hit> hits = docSearch.search(auth.getName(), request.query());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DocSearchService.Hit h : hits) {
            rows.add(ResultView.row("source", h.source(), "score", h.similarityPct(), "text", h.excerpt()));
        }
        return ResultView.table("Documenti pertinenti", List.of(Column.text("source", "Documento"), Column.pct("score", "Somiglianza"),
                Column.text("text", "Passaggio")), rows,
                hits.isEmpty() ? "Nessun passaggio abbastanza simile: prova con altre parole." : hits.size() + " passaggi trovati.",
                "Ricerca per somiglianza di significato: l'ordine indica quanto un passaggio assomiglia alla domanda, non che contenga la risposta.");
    }

    @PostMapping("/ai/notice-draft")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView noticeDraft(@RequestBody TopicRequest request, Authentication auth) {
        NoticeDraftService.Draft d = noticeDraft.draft(auth.getName(), request.topic());
        return ResultView.markdown("Bozza di avviso", "**Titolo:** " + d.title() + "\n\n" + d.body(), Map.of(),
                notes(d.warnings(), "Bozza non pubblicata: rileggila e, se va bene, pubblicala con «Bacheca avvisi» copiando titolo e testo."));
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

        @PostMapping("/docs/index")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView index(Authentication auth) throws IOException {
        DocIndexer.Outcome o = indexer.index(auth.getName());
        activity.record(auth.getName(), ActivityLog.INDEX, o.indexed() + " frammenti da " + o.files() + " file");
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

    private static String[] notes(List<String> warnings, String... fixed) {
        List<String> all = new ArrayList<>(warnings);
        for (String f : fixed) {
            if (f != null && !f.isBlank()) {
                all.add(f);
            }
        }
        return all.toArray(String[]::new);
    }
}
