package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.ai.OutlierService;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.service.CategoryKpi;
import io.github.auticad.retailapi.domain.service.LikeForLike;
import io.github.auticad.retailapi.domain.service.ReorderPlanner;
import io.github.auticad.retailapi.domain.service.RevenueOutliers;
import io.github.auticad.retailapi.domain.service.PeriodComparison;
import io.github.auticad.retailapi.domain.service.ProductRank;
import io.github.auticad.retailapi.domain.service.RankingMetric;
import io.github.auticad.retailapi.domain.service.StoreRevenue;
import io.github.auticad.retailapi.domain.service.WeeklyReport;
import io.github.auticad.retailapi.web.ResultView.Column;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Voci 4-8 e 11: analisi sulle vendite della sorgente corrente (CSV o database), calcolate in memoria. */
@RestController
@RequestMapping("/api/reports")
@Validated
public class ReportController {

    private final SalesStore store;
    private final OutlierService outliers;

    public ReportController(SalesStore store, OutlierService outliers) {
        this.store = store;
        this.outliers = outliers;
    }

    private SalesStore.Snapshot data() {
        SalesStore.Snapshot s = store.current();
        if (s.sales().isEmpty()) {
            throw new IllegalStateException("nessuna vendita caricata: importa il CSV nel database («Importa il CSV nel database») o cambia sorgente («Sorgente dei dati»)");
        }
        return s;
    }

    private static void requirePeriod(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw ApiException.badRequest("la data finale " + to + " precede quella iniziale " + from);
        }
    }

    /** Voce 4 */
    @GetMapping("/weekly")
    public ResultView weekly(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        SalesStore.Snapshot s = data();
        LocalDate day = date != null ? date : WeeklyReport.lastFullWeekMonday(s.sales()).orElse(store.today());
        LocalDate monday = day.minusDays(day.getDayOfWeek().getValue() - 1L);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (WeeklyReport.Row r : WeeklyReport.rows(s.sales(), store.stores(), monday)) {
            Map<String, Object> row = ResultView.row("store", r.store().getName());
            for (int i = 0; i < WeeklyReport.GIORNI.size(); i++) {
                row.put("d" + i, r.piecesOn(DayOfWeek.of(i + 1)));
            }
            row.put("pieces", r.totalPieces());
            row.put("revenue", r.revenue());
            rows.add(row);
        }
        List<Column> cols = new ArrayList<>(List.of(Column.text("store", "Negozio")));
        for (int i = 0; i < WeeklyReport.GIORNI.size(); i++) {
            cols.add(Column.integer("d" + i, WeeklyReport.GIORNI.get(i)));
        }
        cols.add(Column.integer("pieces", "Pezzi"));
        cols.add(Column.eur("revenue", "Fatturato"));
        return ResultView.table("Settimana dal " + monday + " al " + monday.plusDays(6) + " (pezzi venduti per giorno)", cols, rows);
    }

    /** Voce 5 */
    @GetMapping("/by-store")
    public ResultView byStore(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        requirePeriod(from, to);
        List<StoreRevenue> list = data().analytics().revenueByStore(from, to);
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (StoreRevenue r : list) {
            rows.add(ResultView.row("name", r.name(), "city", r.city(), "revenue", r.revenue(), "margin", r.margin(),
                    "marginPct", r.marginPct(), "perSqm", r.revenuePerSqm()));
            total = total.add(r.revenue());
        }
        return ResultView.table("Fatturato e margine per negozio, dal " + from + " al " + to, List.of(
                Column.text("name", "Negozio"), Column.text("city", "Città"), Column.eur("revenue", "Fatturato"),
                Column.eur("margin", "Margine"), Column.pct("marginPct", "Margine %"), Column.eur("perSqm", "€ al mq")), rows,
                "Fatturato della catena: " + String.format(Locale.ITALY, "%,.2f €", total));
    }

    /** Voce 6 */
    @GetMapping("/top-products")
    public ResultView topProducts(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(defaultValue = "REVENUE") RankingMetric metric,
                                  @RequestParam(defaultValue = "5") @Min(1) @Max(12) int limit) {
        requirePeriod(from, to);
        List<ProductRank> top = data().analytics().topProducts(from, to, metric, limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            ProductRank r = top.get(i);
            rows.add(ResultView.row("pos", i + 1, "sku", r.sku(), "name", r.name(), "value", r.value()));
        }
        Column value = metric == RankingMetric.QUANTITY ? Column.integer("value", "Pezzi") : Column.eur("value", metric.label());
        return ResultView.table("Classifica prodotti per " + metric.label() + ", dal " + from + " al " + to,
                List.of(Column.integer("pos", "#"), Column.text("sku", "SKU"), Column.text("name", "Prodotto"), value), rows);
    }

    /** Voce 7 */
    @GetMapping("/by-category")
    public ResultView byCategory(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        requirePeriod(from, to);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CategoryKpi k : data().analytics().marginByCategory(from, to)) {
            rows.add(ResultView.row("category", k.category(), "revenue", k.revenue(), "margin", k.margin(),
                    "marginPct", k.marginPct(), "skus", k.skus()));
        }
        return ResultView.table("Margine per categoria, dal " + from + " al " + to, List.of(
                Column.text("category", "Categoria"), Column.eur("revenue", "Fatturato"), Column.eur("margin", "Margine"),
                Column.pct("marginPct", "Margine %"), Column.integer("skus", "SKU")), rows);
    }

    /** Voce 8 */
    @GetMapping("/compare")
    public ResultView compare(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from1,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to1,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from2,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to2) {
        requirePeriod(from1, to1);
        requirePeriod(from2, to2);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PeriodComparison c : data().analytics().comparePeriods(from1, to1, from2, to2)) {
            rows.add(ResultView.row("store", c.storeId(), "city", c.city(), "r1", c.revenue1(), "r2", c.revenue2(), "change", c.changePct()));
        }
        return ResultView.table("Confronto: " + from1 + "–" + to1 + " contro " + from2 + "–" + to2, List.of(
                Column.text("store", "Negozio"), Column.text("city", "Città"), Column.eur("r1", "Periodo 1"),
                Column.eur("r2", "Periodo 2"), Column.pct("change", "Var. %")), rows);
    }

    /** Soglia di riordino: copertura delle scorte al ritmo di vendita dell'ultima finestra. */
    @GetMapping("/reorder")
    public ResultView reorder(@RequestParam(defaultValue = "30") @Min(7) @Max(90) int days,
                              @RequestParam(defaultValue = "14") @Min(7) @Max(60) int target) {
        SalesStore.Snapshot s = data();
        LocalDate to = s.analytics().lastDate().orElse(store.today());
        LocalDate from = to.minusDays(days - 1L);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ReorderPlanner.Line l : ReorderPlanner.plan(s.sales(), store.products().findAll(), from, to, target)) {
            rows.add(ResultView.row("sku", l.sku(), "name", l.name(), "sold", l.sold(), "avg", l.dailyAverage(), "stock", l.stock(),
                    "coverage", l.coverageDays() == null ? "" : l.coverageDays().toPlainString(), "order", l.toOrder(), "status", l.status().label()));
        }
        return ResultView.table("Soglia di riordino: vendite dal " + from + " al " + to + ", scorta voluta " + target + " giorni", List.of(
                Column.text("sku", "SKU"), Column.text("name", "Prodotto"), Column.integer("sold", "Venduti"), Column.num("avg", "Media al giorno"),
                Column.integer("stock", "Scorta"), Column.text("coverage", "Giorni di copertura"), Column.integer("order", "Da ordinare"),
                Column.text("status", "Stato")), rows,
                "Urgente: meno di " + ReorderPlanner.URGENT_DAYS + " giorni di scorta. La copertura assume che il ritmo di vendita resti quello della finestra: "
                        + "con la stagionalità può essere ottimistica o pessimistica.",
                "Le scorte sono quelle in memoria dell'applicazione (si riportano ai valori iniziali al riavvio): è un aiuto per segnalare i prodotti da guardare, non un sistema di approvvigionamento.");
    }

    /** Anomalie di incasso, senza modello. */
    @GetMapping("/outliers")
    public ResultView outliers(@RequestParam(defaultValue = "30") @Min(7) @Max(90) int days) {
        data();
        OutlierService.Result r = outliers.detect(days);
        return outliersView(r);
    }

    ResultView outliersView(OutlierService.Result r) {
        Map<String, String> cities = new java.util.HashMap<>();
        store.stores().findAll().forEach(x -> cities.put(x.getId(), x.getCity()));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RevenueOutliers.Outlier o : r.outliers()) {
            rows.add(ResultView.row("city", cities.getOrDefault(o.storeId(), o.storeId()), "date", o.date().toString(), "weekday", o.weekday().getDisplayName(TextStyle.FULL, Locale.ITALY),
                    "revenue", o.revenue(), "usual", o.usual(), "dev", o.deviationPct(), "dir", o.above() ? "sopra" : "sotto"));
        }
        return ResultView.table("Anomalie di incasso dal " + r.from() + " al " + r.to(), List.of(
                Column.text("city", "Negozio"), Column.text("date", "Data"), Column.text("weekday", "Giorno"), Column.eur("revenue", "Incasso"),
                Column.eur("usual", "Incasso abituale"), Column.pct("dev", "Scostamento"), Column.text("dir", "Rispetto al solito")), rows,
                r.outliers().isEmpty() ? "Nessuna anomalia su " + r.examinedStoreDays() + " giorni-negozio esaminati."
                        : r.outliers().size() + " anomalie su " + r.examinedStoreDays() + " giorni-negozio esaminati.",
                "Metodo: ogni giorno si confronta con gli stessi giorni della settimana, dello stesso negozio, nelle otto settimane prima e dopo; "
                        + "è segnalato se il punteggio z modificato (basato sulla mediana) supera 3,5 in valore assoluto.",
                "Sono segnali statistici da verificare (chiusure, errori di cassa, promozioni), non errori accertati.");
    }

    /** Confronto like for like con lo stesso periodo dell'anno prima. */
    @GetMapping("/lfl")
    public ResultView lfl(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        requirePeriod(from, to);
        SalesStore.Snapshot s = data();
        List<String> ids = store.stores().findAll().stream().map(Store::getId).toList();
        LikeForLike.Result r = LikeForLike.compare(s.sales(), ids, from, to);
        Map<String, String> cities = new java.util.HashMap<>();
        store.stores().findAll().forEach(x -> cities.put(x.getId(), x.getCity()));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (LikeForLike.Line l : r.lines()) {
            rows.add(ResultView.row("store", cities.getOrDefault(l.storeId(), l.storeId()), "current", l.current(), "previous", l.previous(),
                    "change", l.changePct(), "days", l.currentDays() + " / " + l.previousDays(), "lfl", l.comparable() ? "Sì" : "No"));
        }
        rows.add(ResultView.row("store", "Totale LFL", "current", r.lflCurrent(), "previous", r.lflPrevious(), "change", r.lflChangePct(), "days", "", "lfl", ""));
        List<String> notes = new ArrayList<>();
        notes.add("Periodo di confronto: dal " + r.previousFrom() + " al " + r.previousTo() + " (364 giorni prima: ogni giorno ha il suo omologo dello stesso giorno della settimana).");
        notes.add("Entrano nel totale LFL solo i negozi con vendite in almeno il 90% dei giorni di entrambi i periodi; gli altri si mostrano ma non contano.");
        if (r.lflChangePct() == null) {
            notes.add("Non è calcolabile: nell'anno prima non ci sono vendite confrontabili (la storia dei dati parte il "
                    + s.analytics().firstDate().map(LocalDate::toString).orElse("-") + ").");
        }
        return ResultView.table("Confronto LFL: " + from + "–" + to + " contro lo stesso periodo dell'anno prima", List.of(
                Column.text("store", "Negozio"), Column.eur("current", "Periodo"), Column.eur("previous", "Anno prima"), Column.pct("change", "Var. %"),
                Column.text("days", "Giorni con vendite"), Column.text("lfl", "Comparabile")), rows, notes.toArray(String[]::new));
    }

    /** Voce 11: scarica un CSV (separatore «;», decimali con la virgola, UTF-8 con BOM: si apre in Excel italiano senza sorprese). */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam String kind,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        requirePeriod(from, to);
        StringBuilder csv = new StringBuilder("﻿");
        String name;
        if ("stores".equals(kind)) {
            name = "negozi_" + from + "_" + to + ".csv";
            csv.append("negozio;citta;fatturato;margine;margine_pct;euro_al_mq\n");
            for (StoreRevenue r : data().analytics().revenueByStore(from, to)) {
                csv.append(cell(r.name())).append(';').append(cell(r.city())).append(';').append(num(r.revenue())).append(';')
                        .append(num(r.margin())).append(';').append(num(r.marginPct())).append(';').append(num(r.revenuePerSqm())).append('\n');
            }
        } else if ("categories".equals(kind)) {
            name = "categorie_" + from + "_" + to + ".csv";
            csv.append("categoria;fatturato;margine;margine_pct;sku\n");
            for (CategoryKpi k : data().analytics().marginByCategory(from, to)) {
                csv.append(cell(k.category())).append(';').append(num(k.revenue())).append(';').append(num(k.margin())).append(';')
                        .append(num(k.marginPct())).append(';').append(k.skus()).append('\n');
            }
        } else {
            throw ApiException.badRequest("kind deve essere 'stores' o 'categories'");
        }
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String num(BigDecimal v) {
        return v == null ? "" : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    /** Protegge dall'iniezione di formule: una cella che inizia con = + - @ viene letta da Excel come formula. */
    static String cell(String text) {
        String t = text == null ? "" : text.replace("\"", "\"\"");
        if (!t.isEmpty() && "=+-@".indexOf(t.charAt(0)) >= 0) {
            t = "'" + t;
        }
        return "\"" + t + "\"";
    }
}
