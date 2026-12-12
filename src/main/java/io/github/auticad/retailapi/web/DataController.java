package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.activity.ActivityLog;
import io.github.auticad.retailapi.data.AnalyticsRepository;
import io.github.auticad.retailapi.data.SalesRepository;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.exception.DataImportException;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.service.CategoryKpi;
import io.github.auticad.retailapi.domain.service.MonthOverMonth;
import io.github.auticad.retailapi.domain.service.MonthlyRevenue;
import io.github.auticad.retailapi.domain.service.ProductRank;
import io.github.auticad.retailapi.domain.service.RainImpact;
import io.github.auticad.retailapi.domain.service.WeatherSalesAnalysis;
import io.github.auticad.retailapi.domain.source.ImportResult;
import io.github.auticad.retailapi.domain.weather.City;
import io.github.auticad.retailapi.domain.weather.DailyWeather;
import io.github.auticad.retailapi.domain.weather.StoreLocations;
import io.github.auticad.retailapi.domain.weather.WeatherClient;
import io.github.auticad.retailapi.web.ResultView.Column;
import io.github.auticad.retailapi.web.ResultView.Pair;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Voci 12-15: meteo, sorgente dei dati, importazione del CSV nel database, analisi calcolate dal database. */
@RestController
@RequestMapping("/api")
@Validated
public class DataController {

    private final SalesStore store;
    private final SalesRepository sales;
    private final AnalyticsRepository analytics;
    private final WeatherClient weather = WeatherClient.openMeteo();

    private final ActivityLog activity;

    public DataController(SalesStore store, SalesRepository sales, AnalyticsRepository analytics, ActivityLog activity) {
        this.activity = activity;
        this.store = store;
        this.sales = sales;
        this.analytics = analytics;
    }

    /** Voce 12: incasso medio dei giorni di pioggia contro quello dei giorni asciutti (unica chiamata verso Internet dell'applicazione, escluso OpenAI). */
    @GetMapping("/weather/impact")
    public ResultView weatherImpact(@RequestParam @Pattern(regexp = "[A-Za-z0-9]{1,10}") String store,
                                    @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        String id = store.toUpperCase(Locale.ROOT);
        Store shop = this.store.stores().findById(id).orElseThrow(() -> ApiException.notFound("Negozio sconosciuto: " + id));
        City city = StoreLocations.forStore(shop).orElseThrow(() ->
                ApiException.badRequest("Coordinate non note per " + shop.getCity() + ": impossibile chiedere il meteo."));
        LocalDate yesterday = this.store.today().minusDays(1);
        LocalDate end = month.atEndOfMonth().isAfter(yesterday) ? yesterday : month.atEndOfMonth();
        if (end.isBefore(month.atDay(1))) {
            throw ApiException.badRequest("Il mese non è ancora iniziato: non c'è meteo storico da confrontare.");
        }
        Map<LocalDate, DailyWeather> daily = weather.daily(city, month.atDay(1), end);
        RainImpact r = WeatherSalesAnalysis.rainImpact(this.store.current().sales(), id, month, daily);
        List<Pair> pairs = new ArrayList<>(List.of(
                Pair.text("Negozio", shop.getName() + " (" + shop.getCity() + ")"),
                Pair.text("Mese", month.getMonth().getDisplayName(TextStyle.FULL, Locale.ITALY) + " " + month.getYear()),
                Pair.integer("Giorni di pioggia", r.rainyDays()), Pair.eur("Incasso medio, giorni di pioggia", r.avgRainyRevenue()),
                Pair.integer("Giorni asciutti", r.dryDays()), Pair.eur("Incasso medio, giorni asciutti", r.avgDryRevenue())));
        List<String> notes = new ArrayList<>();
        if (r.comparable()) {
            pairs.add(Pair.pct("Differenza nei giorni di pioggia", r.differencePct()));
        } else {
            notes.add("Confronto non calcolabile: servono almeno un giorno di pioggia e uno asciutto.");
        }
        int missing = month.lengthOfMonth() - r.rainyDays() - r.dryDays();
        if (missing > 0) {
            notes.add(missing + " giorni senza dato meteo (futuri o non ancora pubblicati): esclusi dal confronto.");
        }
        notes.add("Si osserva una correlazione, non una causa: un mese è un campione piccolo.");
        notes.add(WeatherClient.ATTRIBUTION);
        return ResultView.pairs("Vendite e meteo", pairs, notes.toArray(String[]::new));
    }

    /** Voce 13 (lettura) */
    @GetMapping("/source")
    public ResultView source() {
        SalesStore.Snapshot s = store.current();
        return ResultView.pairs("Sorgente dei dati di vendita", List.of(
                Pair.text("Sorgente in uso", s.source() + " (" + s.description() + ")"),
                Pair.integer("Vendite in memoria", s.sales().size()),
                Pair.text("Periodo coperto", s.analytics().firstDate().map(LocalDate::toString).orElse("-") + " → "
                        + s.analytics().lastDate().map(LocalDate::toString).orElse("-")),
                Pair.integer("Vendite nel database", sales.count()),
                Pair.text("File CSV", store.csvFile().toString())));
    }

    public record SourceRequest(SalesStore.Source source) {
    }

    /** Voce 13 (cambio) */
    @PostMapping("/source")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView changeSource(@RequestBody SourceRequest request, Authentication auth) throws DataImportException {
        if (request.source() == null) {
            throw ApiException.badRequest("source deve essere CSV oppure DATABASE");
        }
        store.switchTo(request.source());
        activity.record(auth.getName(), ActivityLog.SOURCE, request.source().name());
        return source();
    }

    public record ImportRequest(boolean replace) {
    }

    /** Voce 14: copia il CSV nella tabella sales in una sola transazione (o tutte le righe o nessuna). */
    @PostMapping("/source/import")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView importCsv(@RequestBody ImportRequest request, Authentication auth) throws DataImportException {
        ImportResult csv = store.readCsv();
        if (csv.sales().isEmpty()) {
            throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "Nessuna vendita valida in " + store.csvFile());
        }
        int written = sales.insertAll(csv.sales(), request.replace());
        activity.record(auth.getName(), ActivityLog.IMPORT, written + " vendite, " + (request.replace() ? "sostituzione" : "aggiunta"));
        List<String> notes = new ArrayList<>();
        csv.errors().stream().limit(5).forEach(e -> notes.add("Riga scartata: " + e));
        if (csv.errors().size() > 5) {
            notes.add("... e altre " + (csv.errors().size() - 5) + " righe scartate.");
        }
        return ResultView.pairs("Importazione completata", List.of(
                Pair.integer("Vendite scritte", written), Pair.integer("Righe scartate", csv.errors().size()),
                Pair.text("Modalità", request.replace() ? "sostituzione" : "aggiunta"),
                Pair.integer("Vendite nel database ora", sales.count())), notes.toArray(String[]::new))
                .withNotes(List.of("La sorgente in uso non cambia da sola: usa «Sorgente dei dati» per ricaricare i dati dal database."));
    }

    /** Voce 15 */
    @GetMapping("/db/analysis")
    public ResultView dbAnalysis(@RequestParam String type,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                 @RequestParam(defaultValue = "5") @Min(1) @Max(12) int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        switch (type) {
            case "revenue-by-store-month" -> {
                for (MonthlyRevenue m : analytics.revenueByStoreAndMonth()) {
                    rows.add(ResultView.row("store", m.storeId(), "city", m.city(), "month", YearMonth.from(m.month()).toString(), "revenue", m.revenue()));
                }
                return ResultView.table("Fatturato per negozio e mese (dal database)", List.of(Column.text("store", "Negozio"),
                        Column.text("city", "Città"), Column.text("month", "Mese"), Column.eur("revenue", "Fatturato")), rows);
            }
            case "top-margin" -> {
                LocalDate[] p = period(from, to);
                List<ProductRank> top = analytics.topProductsByMargin(p[0], p[1], limit);
                for (int i = 0; i < top.size(); i++) {
                    rows.add(ResultView.row("pos", i + 1, "sku", top.get(i).sku(), "name", top.get(i).name(), "margin", top.get(i).value()));
                }
                return ResultView.table("Prodotti per margine, dal " + p[0] + " al " + p[1], List.of(Column.integer("pos", "#"),
                        Column.text("sku", "SKU"), Column.text("name", "Prodotto"), Column.eur("margin", "Margine")), rows);
            }
            case "margin-by-category" -> {
                LocalDate[] p = period(from, to);
                for (CategoryKpi k : analytics.marginByCategory(p[0], p[1])) {
                    rows.add(ResultView.row("category", k.category(), "revenue", k.revenue(), "margin", k.margin(),
                            "marginPct", k.marginPct(), "skus", k.skus()));
                }
                return ResultView.table("Margine per categoria, dal " + p[0] + " al " + p[1], List.of(Column.text("category", "Categoria"),
                        Column.eur("revenue", "Fatturato"), Column.eur("margin", "Margine"), Column.pct("marginPct", "Margine %"),
                        Column.integer("skus", "SKU")), rows);
            }
            case "month-over-month" -> {
                for (MonthOverMonth m : analytics.monthOverMonth()) {
                    rows.add(ResultView.row("store", m.storeId(), "month", YearMonth.from(m.month()).toString(), "revenue", m.revenue(),
                            "change", m.hasChange() ? m.changePct() : null, "rank", m.rank()));
                }
                return ResultView.table("Variazione mensile e classifica dei negozi", List.of(Column.text("store", "Negozio"),
                        Column.text("month", "Mese"), Column.eur("revenue", "Fatturato"), Column.pct("change", "Var. %"),
                        Column.integer("rank", "Pos.")), rows, "Var. % vuota nel primo mese: non esiste un mese precedente.");
            }
            default -> throw ApiException.badRequest("type non ammesso: revenue-by-store-month, top-margin, margin-by-category, month-over-month");
        }
    }

    private LocalDate[] period(LocalDate from, LocalDate to) {
        SalesStore.Snapshot s = store.current();
        LocalDate f = from != null ? from : s.analytics().firstDate().orElse(store.today());
        LocalDate t = to != null ? to : s.analytics().lastDate().orElse(store.today());
        if (t.isBefore(f)) {
            throw ApiException.badRequest("la data finale " + t + " precede quella iniziale " + f);
        }
        return new LocalDate[]{f, t};
    }
}
