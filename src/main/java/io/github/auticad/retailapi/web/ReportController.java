package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.service.CategoryKpi;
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

    public ReportController(SalesStore store) {
        this.store = store;
    }

    private SalesStore.Snapshot data() {
        SalesStore.Snapshot s = store.current();
        if (s.sales().isEmpty()) {
            throw new IllegalStateException("nessuna vendita caricata: importa il CSV nel database (voce 14) o cambia sorgente (voce 13)");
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
