package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.model.Sale;
import io.github.auticad.retailapi.domain.service.ReorderPlanner;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * I fatti dell'ultimo giorno con vendite, già calcolati, per il briefing: il modello li racconta, non li calcola.
 *
 * Due confronti, entrambi a parità di giorno della settimana: con la media degli stessi giorni delle otto settimane precedenti
 * e con lo stesso giorno dell'anno prima (364 giorni prima), quest'ultimo solo sui negozi che hanno venduto in entrambi.
 * Un confronto che manca (dati insufficienti) resta null e nella tabella compare come «n.d.».
 */
public record BriefingFacts(LocalDate day, int stores, BigDecimal revenue, BigDecimal usualRevenue, BigDecimal changeVsUsualPct,
                            BigDecimal yearAgoRevenue, BigDecimal changeVsYearAgoPct, String topStore, BigDecimal topStoreRevenue,
                            String topProduct, BigDecimal topProductRevenue, List<Urgent> urgent, List<String> noticeTitles) {

    public record Urgent(String name, int stock, BigDecimal coverageDays) {
    }

    static final int WEEKS_BACK = 8;
    static final int MIN_BASELINE_DAYS = 4;
    static final int REORDER_WINDOW_DAYS = 30;
    static final int MAX_URGENT = 3;

    public BriefingFacts {
        urgent = List.copyOf(urgent);
        noticeTitles = List.copyOf(noticeTitles);
    }

    public static Optional<BriefingFacts> of(Collection<Sale> sales, Collection<Product> products, Map<String, String> storeNames,
                                             List<String> noticeTitles) {
        Optional<LocalDate> last = sales.stream().map(Sale::date).max(Comparator.naturalOrder());
        if (last.isEmpty()) {
            return Optional.empty();
        }
        LocalDate day = last.get();
        Map<LocalDate, Map<String, BigDecimal>> byDayStore = new HashMap<>();
        Map<String, BigDecimal> productRevenue = new HashMap<>();
        for (Sale s : sales) {
            byDayStore.computeIfAbsent(s.date(), k -> new HashMap<>()).merge(s.storeId(), s.amount(), BigDecimal::add);
            if (s.date().equals(day)) {
                productRevenue.merge(s.sku(), s.amount(), BigDecimal::add);
            }
        }
        Map<String, BigDecimal> today = byDayStore.get(day);
        BigDecimal revenue = sum(today.values());

        List<BigDecimal> same = new ArrayList<>();
        for (int w = 1; w <= WEEKS_BACK; w++) {
            Map<String, BigDecimal> d = byDayStore.get(day.minusWeeks(w));
            if (d != null) {
                same.add(sum(d.values()));
            }
        }
        BigDecimal usual = same.size() < MIN_BASELINE_DAYS ? null
                : sum(same).divide(BigDecimal.valueOf(same.size()), 2, RoundingMode.HALF_UP);

        BigDecimal yearAgo = null;
        BigDecimal yearAgoChange = null;
        Map<String, BigDecimal> before = byDayStore.get(day.minusDays(364));
        if (before != null) {
            Set<String> both = new HashSet<>(today.keySet());
            both.retainAll(before.keySet());
            if (!both.isEmpty()) {
                BigDecimal now = sum(both.stream().map(today::get).toList());
                yearAgo = sum(both.stream().map(before::get).toList());
                yearAgoChange = percent(now, yearAgo);
            }
        }

        Map.Entry<String, BigDecimal> bestStore = today.entrySet().stream()
                .max(Map.Entry.<String, BigDecimal>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElseThrow();
        Map<String, String> productNames = new HashMap<>();
        products.forEach(p -> productNames.put(p.getSku(), p.getName()));
        Map.Entry<String, BigDecimal> bestProduct = productRevenue.entrySet().stream()
                .max(Map.Entry.<String, BigDecimal>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElseThrow();

        List<Urgent> urgent = ReorderPlanner.plan(sales, products, day.minusDays(REORDER_WINDOW_DAYS - 1L), day, 14).stream()
                .filter(l -> l.status() == ReorderPlanner.Status.URGENTE).limit(MAX_URGENT)
                .map(l -> new Urgent(l.name(), l.stock(), l.coverageDays())).toList();

        return Optional.of(new BriefingFacts(day, today.size(), revenue.setScale(2, RoundingMode.HALF_UP), usual, percent(revenue, usual),
                yearAgo, yearAgoChange, storeNames.getOrDefault(bestStore.getKey(), bestStore.getKey()), bestStore.getValue().setScale(2, RoundingMode.HALF_UP),
                productNames.getOrDefault(bestProduct.getKey(), bestProduct.getKey()), bestProduct.getValue().setScale(2, RoundingMode.HALF_UP),
                urgent, noticeTitles));
    }

    private static BigDecimal sum(Collection<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal percent(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return null;
        }
        return value.subtract(base).multiply(BigDecimal.valueOf(100)).divide(base, 1, RoundingMode.HALF_UP);
    }

    public static String weekday(LocalDate day) {
        return day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ITALY);
    }

    /** La tabella testuale che entra nel prompt: euro interi, variazioni con una cifra decimale. */
    public String table() {
        StringBuilder sb = new StringBuilder();
        sb.append("Giorno: ").append(weekday(day)).append(' ').append(day.getDayOfMonth()).append(' ')
                .append(day.getMonth().getDisplayName(TextStyle.FULL, Locale.ITALY)).append(' ').append(day.getYear()).append('\n');
        sb.append("Negozi con vendite: ").append(stores).append('\n');
        sb.append("Fatturato del giorno in euro: ").append(euro(revenue)).append('\n');
        sb.append("Media in euro degli stessi giorni della settimana nelle otto settimane precedenti: ").append(euro(usualRevenue)).append('\n');
        sb.append("Variazione sulla media: ").append(KpiSnapshot.percent(changeVsUsualPct)).append('\n');
        sb.append("Stesso giorno dell'anno prima, negozi confrontabili, fatturato in euro: ").append(euro(yearAgoRevenue)).append('\n');
        sb.append("Variazione sull'anno prima: ").append(KpiSnapshot.percent(changeVsYearAgoPct)).append('\n');
        sb.append("Negozio migliore: ").append(topStore).append(", ").append(euro(topStoreRevenue)).append(" euro\n");
        sb.append("Prodotto più venduto per fatturato: ").append(topProduct).append(", ").append(euro(topProductRevenue)).append(" euro\n");
        sb.append("Prodotti con scorta per meno di sette giorni al ritmo degli ultimi trenta:\n");
        if (urgent.isEmpty()) {
            sb.append("nessuno\n");
        }
        for (Urgent u : urgent) {
            sb.append(u.name()).append(" | ").append(u.stock()).append(" pezzi in magazzino | ")
                    .append(String.format(Locale.ITALY, "%.1f", u.coverageDays())).append(" giorni di copertura\n");
        }
        sb.append("Titoli degli avvisi in bacheca:\n");
        if (noticeTitles.isEmpty()) {
            sb.append("nessuno\n");
        }
        noticeTitles.forEach(t -> sb.append("- ").append(t.replace("<", "‹").replace(">", "›")).append('\n'));
        return sb.toString();
    }

    private static String euro(BigDecimal value) {
        return value == null ? "n.d." : String.format(Locale.ITALY, "%,.0f", value);
    }

    public List<Double> percentages() {
        List<Double> out = new ArrayList<>();
        if (changeVsUsualPct != null) {
            out.add(changeVsUsualPct.doubleValue());
        }
        if (changeVsYearAgoPct != null) {
            out.add(changeVsYearAgoPct.doubleValue());
        }
        return out;
    }

    /** Numeri citabili: i valori dei dati, la data, il numero di negozi, le settimane e i giorni di finestra, e i numeri scritti nei titoli degli avvisi. */
    public List<Double> numbers() {
        List<Double> out = new ArrayList<>(percentages());
        for (BigDecimal v : new BigDecimal[]{revenue, usualRevenue, yearAgoRevenue, topStoreRevenue, topProductRevenue}) {
            if (v != null) {
                out.add(v.doubleValue());
            }
        }
        out.add((double) day.getDayOfMonth());
        out.add((double) day.getYear());
        out.add((double) stores);
        out.add((double) WEEKS_BACK);
        out.add((double) REORDER_WINDOW_DAYS);
        out.add(7.0);
        out.add((double) MAX_URGENT);
        for (Urgent u : urgent) {
            out.add((double) u.stock());
            out.add(u.coverageDays().doubleValue());
        }
        noticeTitles.forEach(t -> out.addAll(NumberGuard.numbersIn(t)));
        return out;
    }

    public DayOfWeek weekdayOfDay() {
        return day.getDayOfWeek();
    }
}
