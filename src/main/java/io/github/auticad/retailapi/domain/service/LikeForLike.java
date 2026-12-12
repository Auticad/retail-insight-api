package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Confronto «like for like» (LFL, a parità di perimetro): le vendite di un periodo contro quelle dello stesso periodo dell'anno
 * prima, spostato di 52 settimane (364 giorni) perché ogni giorno trovi il suo omologo dello stesso giorno della settimana:
 * il primo sabato di novembre si confronta con un sabato, non con un giovedì. Ne fanno parte solo i negozi comparabili,
 * cioè con vendite in almeno il 90% dei giorni di entrambi i periodi: un negozio chiuso per lavori, o aperto da poco, non
 * si confronta con sé stesso e non entra nel totale LFL (si mostra comunque, segnalato).
 *
 * Non corregge per prezzi, promozioni, meteo o numero di festività: è l'allineamento di calendario usato di norma nel retail.
 */
public final class LikeForLike {

    /** Quota minima di giorni con vendite, in entrambi i periodi, perché un negozio sia comparabile. */
    public static final double MIN_OPEN_SHARE = 0.9;
    public static final int SHIFT_DAYS = 364;

    /** changePct è null quando il confronto non è calcolabile (precedente a zero). */
    public record Line(String storeId, BigDecimal current, BigDecimal previous, int currentDays, int previousDays,
                       BigDecimal changePct, boolean comparable) {
    }

    public record Result(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, List<Line> lines,
                         BigDecimal lflCurrent, BigDecimal lflPrevious, BigDecimal lflChangePct) {
    }

    private LikeForLike() {
    }

    public static Result compare(Collection<Sale> sales, Collection<String> storeIds, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la data finale " + to + " precede quella iniziale " + from);
        }
        LocalDate pFrom = from.minusDays(SHIFT_DAYS);
        LocalDate pTo = to.minusDays(SHIFT_DAYS);
        long length = to.toEpochDay() - from.toEpochDay() + 1;
        Map<String, BigDecimal> cur = new HashMap<>();
        Map<String, BigDecimal> prev = new HashMap<>();
        Map<String, Set<LocalDate>> curDays = new HashMap<>();
        Map<String, Set<LocalDate>> prevDays = new HashMap<>();
        for (Sale s : sales) {
            if (!s.date().isBefore(from) && !s.date().isAfter(to)) {
                cur.merge(s.storeId(), s.amount(), BigDecimal::add);
                curDays.computeIfAbsent(s.storeId(), k -> new HashSet<>()).add(s.date());
            } else if (!s.date().isBefore(pFrom) && !s.date().isAfter(pTo)) {
                prev.merge(s.storeId(), s.amount(), BigDecimal::add);
                prevDays.computeIfAbsent(s.storeId(), k -> new HashSet<>()).add(s.date());
            }
        }
        List<Line> lines = new ArrayList<>();
        BigDecimal lflCur = BigDecimal.ZERO;
        BigDecimal lflPrev = BigDecimal.ZERO;
        for (String id : storeIds.stream().sorted().toList()) {
            BigDecimal c = cur.getOrDefault(id, BigDecimal.ZERO);
            BigDecimal p = prev.getOrDefault(id, BigDecimal.ZERO);
            int cd = curDays.getOrDefault(id, Set.of()).size();
            int pd = prevDays.getOrDefault(id, Set.of()).size();
            boolean comparable = p.signum() > 0 && cd >= MIN_OPEN_SHARE * length && pd >= MIN_OPEN_SHARE * length;
            BigDecimal change = p.signum() == 0 ? null : change(c, p);
            lines.add(new Line(id, c.setScale(2, RoundingMode.HALF_UP), p.setScale(2, RoundingMode.HALF_UP), cd, pd, change, comparable));
            if (comparable) {
                lflCur = lflCur.add(c);
                lflPrev = lflPrev.add(p);
            }
        }
        BigDecimal total = lflPrev.signum() == 0 ? null : change(lflCur, lflPrev);
        return new Result(from, to, pFrom, pTo, List.copyOf(lines), lflCur.setScale(2, RoundingMode.HALF_UP),
                lflPrev.setScale(2, RoundingMode.HALF_UP), total);
    }

    private static BigDecimal change(BigDecimal current, BigDecimal previous) {
        return current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous, 1, RoundingMode.HALF_UP);
    }
}
