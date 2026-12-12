package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.model.Sale;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Quanto durano le scorte di ogni prodotto, in base alle vendite recenti, e quanti pezzi ordinare per coprire i giorni voluti.
 * Calcolo semplice e dichiarato: la media dei pezzi venduti al giorno nella finestra, senza stagionalità né tempi di consegna.
 * È un aiuto per segnalare i prodotti da guardare, non un sistema di approvvigionamento.
 */
public final class ReorderPlanner {

    /** Sotto questa copertura (in giorni) un prodotto è «urgente». */
    public static final int URGENT_DAYS = 7;

    public enum Status {
        URGENTE("Urgente"), ATTENZIONE("Attenzione"), OK("Ok"), SENZA_VENDITE("Senza vendite");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * @param coverageDays giorni di scorta con il ritmo di vendita della finestra; null se non ci sono vendite
     * @param toOrder      pezzi da ordinare per coprire i giorni voluti (0 se bastano le scorte)
     */
    public record Line(String sku, String name, int sold, BigDecimal dailyAverage, int stock, BigDecimal coverageDays,
                       int toOrder, Status status) {
    }

    private ReorderPlanner() {
    }

    /**
     * @param from       primo giorno della finestra (incluso)
     * @param to         ultimo giorno (incluso)
     * @param targetDays giorni di scorta che si vogliono avere dopo l'ordine
     * @return le righe ordinate dalla copertura più bassa; i prodotti senza vendite in fondo
     */
    public static List<Line> plan(Collection<Sale> sales, Collection<Product> products, LocalDate from, LocalDate to, int targetDays) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la finestra termina prima di iniziare");
        }
        if (targetDays < 1) {
            throw new IllegalArgumentException("i giorni di copertura voluti devono essere almeno 1");
        }
        long window = ChronoUnit.DAYS.between(from, to) + 1;
        Map<String, Integer> soldBySku = new HashMap<>();
        for (Sale s : sales) {
            if (!s.date().isBefore(from) && !s.date().isAfter(to)) {
                soldBySku.merge(s.sku(), s.quantity(), Integer::sum);
            }
        }
        List<Line> lines = new ArrayList<>();
        for (Product p : products) {
            int sold = soldBySku.getOrDefault(p.getSku(), 0);
            BigDecimal average = BigDecimal.valueOf(sold).divide(BigDecimal.valueOf(window), 2, RoundingMode.HALF_UP);
            if (sold == 0) {
                lines.add(new Line(p.getSku(), p.getName(), 0, average, p.getStock(), null, 0, Status.SENZA_VENDITE));
                continue;
            }
            BigDecimal coverage = BigDecimal.valueOf(p.getStock()).multiply(BigDecimal.valueOf(window))
                    .divide(BigDecimal.valueOf(sold), 1, RoundingMode.HALF_UP);
            int needed = BigDecimal.valueOf(sold).multiply(BigDecimal.valueOf(targetDays))
                    .divide(BigDecimal.valueOf(window), 0, RoundingMode.CEILING).intValueExact();
            int toOrder = Math.max(0, needed - p.getStock());
            Status status = coverage.compareTo(BigDecimal.valueOf(URGENT_DAYS)) < 0 ? Status.URGENTE
                    : coverage.compareTo(BigDecimal.valueOf(targetDays)) < 0 ? Status.ATTENZIONE : Status.OK;
            lines.add(new Line(p.getSku(), p.getName(), sold, average, p.getStock(), coverage, toOrder, status));
        }
        lines.sort(Comparator.comparing((Line l) -> l.coverageDays() == null)
                .thenComparing(Line::coverageDays, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Line::sku));
        return List.copyOf(lines);
    }
}
