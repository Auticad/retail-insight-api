package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RevenueOutliersTest {

    private static final LocalDate FIRST_MONDAY = LocalDate.of(2026, 9, 7);

    /** Dodici lunedì consecutivi con incassi quasi uguali (100 ± qualche euro) e un negozio S1; l'ultimo lunedì è modificabile. */
    private static List<Sale> mondays(double lastRevenue) {
        double[] regular = {100, 104, 96, 101, 99, 103, 97, 102, 98, 100, 105};
        List<Sale> sales = new ArrayList<>();
        for (int i = 0; i < regular.length; i++) {
            sales.add(day("S1", FIRST_MONDAY.plusWeeks(i), regular[i]));
        }
        sales.add(day("S1", FIRST_MONDAY.plusWeeks(regular.length), lastRevenue));
        return sales;
    }

    private static Sale day(String store, LocalDate date, double revenue) {
        return new Sale(store, "A", date, 1, BigDecimal.valueOf(revenue));
    }

    private static final LocalDate END = FIRST_MONDAY.plusWeeks(11);

    @Test
    void aMuchLowerMondayIsFlaggedAgainstTheOtherMondays() {
        List<RevenueOutliers.Outlier> found = RevenueOutliers.detect(mondays(40), Set.of("S1"), END, END);
        assertThat(found).hasSize(1);
        RevenueOutliers.Outlier o = found.getFirst();
        assertThat(o.date()).isEqualTo(END);
        assertThat(o.weekday()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(o.above()).isFalse();
        assertThat(o.usual()).isEqualByComparingTo("100.00");
        assertThat(o.deviationPct()).isEqualByComparingTo("-60.0");
    }

    @Test
    void aMuchHigherMondayIsFlaggedAsAbove() {
        assertThat(RevenueOutliers.detect(mondays(250), Set.of("S1"), END, END)).singleElement().satisfies(o -> assertThat(o.above()).isTrue());
    }

    @Test
    void aNormalDayIsNotFlagged() {
        assertThat(RevenueOutliers.detect(mondays(101), Set.of("S1"), END, END)).isEmpty();
    }

    @Test
    void aSaturdayIsNotComparedWithMondays() {
        // i sabati incassano 3 volte i lunedì ma sono tutti simili tra loro: nessuna anomalia
        List<Sale> sales = new ArrayList<>(mondays(100));
        double[] saturdays = {300, 305, 295, 302, 298, 301, 299, 304, 296, 300, 303, 301};
        for (int i = 0; i < saturdays.length; i++) {
            sales.add(day("S1", FIRST_MONDAY.plusDays(5).plusWeeks(i), saturdays[i]));
        }
        assertThat(RevenueOutliers.detect(sales, Set.of("S1"), FIRST_MONDAY, END.plusDays(6))).isEmpty();
    }

    @Test
    void onlyDaysInsideTheWindowAreReportedButTheWholeHistoryDefinesTheUsualValue() {
        List<RevenueOutliers.Outlier> before = RevenueOutliers.detect(mondays(40), Set.of("S1"), FIRST_MONDAY, END.minusDays(1));
        assertThat(before).isEmpty();
    }

    @Test
    void tooFewSameWeekdaysGiveNoJudgement() {
        List<Sale> few = List.of(day("S1", FIRST_MONDAY, 100), day("S1", FIRST_MONDAY.plusWeeks(1), 101), day("S1", FIRST_MONDAY.plusWeeks(2), 5));
        assertThat(RevenueOutliers.detect(few, Set.of("S1"), FIRST_MONDAY, FIRST_MONDAY.plusWeeks(2))).isEmpty();
    }

    @Test
    void identicalRevenuesHaveNoDispersionAndAreSkipped() {
        List<Sale> flat = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            flat.add(day("S1", FIRST_MONDAY.plusWeeks(i), 100));
        }
        flat.add(day("S1", FIRST_MONDAY.plusWeeks(8), 10));
        assertThat(RevenueOutliers.detect(flat, Set.of("S1"), FIRST_MONDAY, FIRST_MONDAY.plusWeeks(8))).isEmpty();
    }

    @Test
    void unknownStoresAreIgnoredAndTheWindowMustBeValid() {
        assertThat(RevenueOutliers.detect(mondays(40), Set.of("S9"), END, END)).isEmpty();
        assertThatThrownBy(() -> RevenueOutliers.detect(List.of(), Set.of(), END, FIRST_MONDAY)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void medianHandlesEvenAndOddCounts() {
        assertThat(RevenueOutliers.median(List.of(3.0, 1.0, 2.0))).isEqualTo(2.0);
        assertThat(RevenueOutliers.median(List.of(4.0, 1.0, 2.0, 3.0))).isEqualTo(2.5);
    }
}
