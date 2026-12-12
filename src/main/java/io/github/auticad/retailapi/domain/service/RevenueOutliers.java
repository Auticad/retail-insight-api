package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Giorni in cui un negozio ha incassato molto più o molto meno del solito.
 *
 * Il «solito» di un giorno è la mediana degli incassi dello stesso negozio negli stessi giorni della settimana delle otto settimane
 * prima e delle otto dopo (il giorno stesso compreso): i sabati si confrontano con i sabati, e con una finestra di quattro mesi
 * la stagione (saldi, Natale, agosto) non fa sembrare anomalo un intero mese. Un confronto con la media di tutti i giorni
 * segnalerebbe ogni sabato, perché nei dati di prova il sabato incassa quasi il doppio del lunedì.
 *
 * La distanza si misura con lo scarto assoluto mediano (MAD), robusto ai valori estremi, trasformato in punteggio z modificato
 * (Iglewicz e Hoaglin): z = 0,6745 × (incasso − mediana) / MAD. Si segnala da |z| ≥ 3,5.
 *
 * Limite dichiarato: ogni giorno è giudicato su una quindicina di osservazioni; gli esiti sono segnali da verificare, non verdetti.
 * Non è il confronto LFL anno su anno (vedi {@link LikeForLike}): risponde a un'altra domanda, «oggi è strano rispetto a questi mesi?».
 */
public final class RevenueOutliers {

    public static final double THRESHOLD = 3.5;
    private static final double SCALE = 0.6745;
    /** Servono almeno questi giorni della settimana omologhi nella finestra per stimare il «solito». */
    private static final int MIN_SAMPLES = 6;
    private static final int WEEKS_AROUND = 8;

    public record Outlier(String storeId, LocalDate date, DayOfWeek weekday, BigDecimal revenue, BigDecimal usual,
                          BigDecimal deviationPct, double score) {

        public boolean above() {
            return score > 0;
        }
    }

    private RevenueOutliers() {
    }

    /**
     * @param sales  tutte le vendite disponibili: servono anche quelle fuori finestra per stimare il «solito»
     * @param stores negozi da considerare; le vendite di altri negozi sono ignorate
     * @param from   primo giorno da esaminare (incluso)
     * @param to     ultimo giorno da esaminare (incluso)
     * @return gli scostamenti nella finestra, dal più forte al più debole
     */
    public static List<Outlier> detect(Collection<Sale> sales, Set<String> stores, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la finestra termina prima di iniziare");
        }
        // incasso per negozio e giorno; i giorni senza vendite (chiusure) non esistono nei dati e non entrano nel calcolo
        Map<String, Map<LocalDate, BigDecimal>> byStore = new HashMap<>();
        for (Sale s : sales) {
            if (stores.contains(s.storeId())) {
                byStore.computeIfAbsent(s.storeId(), k -> new TreeMap<>()).merge(s.date(), s.amount(), BigDecimal::add);
            }
        }
        List<Outlier> out = new ArrayList<>();
        for (Map.Entry<String, Map<LocalDate, BigDecimal>> store : byStore.entrySet()) {
            Map<DayOfWeek, TreeMap<LocalDate, BigDecimal>> byWeekday = new HashMap<>();
            for (Map.Entry<LocalDate, BigDecimal> day : store.getValue().entrySet()) {
                byWeekday.computeIfAbsent(day.getKey().getDayOfWeek(), k -> new TreeMap<>()).put(day.getKey(), day.getValue());
            }
            for (Map.Entry<DayOfWeek, TreeMap<LocalDate, BigDecimal>> group : byWeekday.entrySet()) {
                TreeMap<LocalDate, BigDecimal> days = group.getValue();
                for (Map.Entry<LocalDate, BigDecimal> day : days.subMap(from, true, to, true).entrySet()) {
                    List<Double> around = days.subMap(day.getKey().minusWeeks(WEEKS_AROUND), true, day.getKey().plusWeeks(WEEKS_AROUND), true)
                            .values().stream().map(BigDecimal::doubleValue).toList();
                    if (around.size() < MIN_SAMPLES) {
                        continue;
                    }
                    double median = median(around);
                    double mad = median(around.stream().map(v -> Math.abs(v - median)).toList());
                    if (mad == 0) {
                        continue;                                // incassi tutti uguali: nessuna dispersione da cui misurare
                    }
                    double z = SCALE * (day.getValue().doubleValue() - median) / mad;
                    if (Math.abs(z) >= THRESHOLD) {
                        BigDecimal usual = BigDecimal.valueOf(median).setScale(2, RoundingMode.HALF_UP);
                        BigDecimal deviation = usual.signum() == 0 ? null
                                : day.getValue().subtract(usual).multiply(BigDecimal.valueOf(100)).divide(usual, 1, RoundingMode.HALF_UP);
                        out.add(new Outlier(store.getKey(), day.getKey(), group.getKey(), day.getValue().setScale(2, RoundingMode.HALF_UP),
                                usual, deviation, z));
                    }
                }
            }
        }
        out.sort(Comparator.comparingDouble((Outlier o) -> Math.abs(o.score())).reversed()
                .thenComparing(Outlier::date).thenComparing(Outlier::storeId));
        return List.copyOf(out);
    }

    static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }
}
