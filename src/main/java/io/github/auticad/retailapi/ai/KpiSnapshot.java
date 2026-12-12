package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.domain.service.MonthOverMonth;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * I KPI di un mese pronti per il modello: tutto ciò che va calcolato è calcolato qui, totale di catena compreso.
 */
public record KpiSnapshot(YearMonth month, List<Row> stores, BigDecimal total, BigDecimal totalChangePct) {

    /** Una riga per negozio; changePct è null se non esiste un mese precedente. */
    public record Row(String storeId, String name, BigDecimal revenue, BigDecimal changePct) {
    }

    public KpiSnapshot {
        stores = List.copyOf(stores);
    }

    /**
     * @param history    tutte le righe della query month_over_month
     * @param month      il mese da commentare
     * @param storeNames nome di ogni negozio per codice; se manca si usa il codice
     * @throws IllegalArgumentException se nel mese non ci sono vendite
     */
    public static KpiSnapshot of(List<MonthOverMonth> history, YearMonth month, Map<String, String> storeNames) {
        List<Row> rows = history.stream()
                .filter(m -> YearMonth.from(m.month()).equals(month))
                .sorted(Comparator.comparing(MonthOverMonth::revenue).reversed().thenComparing(MonthOverMonth::storeId))
                .map(m -> new Row(m.storeId(), storeNames.getOrDefault(m.storeId(), m.storeId()),
                        m.revenue(), m.changePct()))
                .toList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("nessuna vendita nel database per " + label(month));
        }
        BigDecimal total = rows.stream().map(Row::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
        // la variazione di catena si calcola solo se il mese precedente copre gli stessi negozi
        List<MonthOverMonth> previous = history.stream()
                .filter(m -> YearMonth.from(m.month()).equals(month.minusMonths(1)))
                .toList();
        BigDecimal totalChange = null;
        if (previous.stream().map(MonthOverMonth::storeId).sorted().toList()
                .equals(rows.stream().map(Row::storeId).sorted().toList())) {
            BigDecimal before = previous.stream().map(MonthOverMonth::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (before.signum() != 0) {
                totalChange = total.subtract(before).multiply(BigDecimal.valueOf(100))
                        .divide(before, 2, RoundingMode.HALF_UP);
            }
        }
        return new KpiSnapshot(month, rows, total, totalChange);
    }

    public static String label(YearMonth month) {
        return month.getMonth().getDisplayName(TextStyle.FULL, Locale.ITALY) + " " + month.getYear();
    }

    /** La tabella testuale che entra nel prompt: euro interi e una cifra decimale per le variazioni. */
    public String table() {
        StringBuilder sb = new StringBuilder();
        sb.append("Mese: ").append(label(month)).append('\n');
        sb.append("negozio | fatturato in euro | variazione sul mese precedente\n");
        for (Row r : stores) {
            sb.append(r.name()).append(" | ").append(euro(r.revenue())).append(" | ").append(percent(r.changePct())).append('\n');
        }
        sb.append("Totale catena | ").append(euro(total)).append(" | ").append(percent(totalChangePct)).append('\n');
        return sb.toString();
    }

    private static String euro(BigDecimal value) {
        return String.format(Locale.ITALY, "%,.0f", value);
    }

    static String percent(BigDecimal value) {
        return value == null ? "n.d." : String.format(Locale.ITALY, "%+.1f%%", value);
    }

    /** Le variazioni percentuali presenti nei dati: le sole che un commento può scrivere seguite da «%». */
    public List<Double> percentages() {
        List<Double> out = new ArrayList<>();
        for (Row r : stores) {
            if (r.changePct() != null) {
                out.add(r.changePct().doubleValue());
            }
        }
        if (totalChangePct != null) {
            out.add(totalChangePct.doubleValue());
        }
        return out;
    }

    /** Tutti i numeri che un commento può legittimamente citare: valori dei dati, anno e numero di negozi. */
    public List<Double> numbers() {
        List<Double> out = new ArrayList<>(percentages());
        stores.forEach(r -> out.add(r.revenue().doubleValue()));
        out.add(total.doubleValue());
        out.add((double) month.getYear());
        out.add((double) stores.size());
        return out;
    }
}
