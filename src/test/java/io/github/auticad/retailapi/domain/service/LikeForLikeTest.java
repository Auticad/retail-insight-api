package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LikeForLikeTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 2);        // lunedì
    private static final LocalDate TO = LocalDate.of(2026, 11, 8);          // domenica: una settimana intera

    private static void week(List<Sale> out, String store, LocalDate first, double perDay, int days) {
        for (int i = 0; i < days; i++) {
            out.add(new Sale(store, "A", first.plusDays(i), 1, BigDecimal.valueOf(perDay)));
        }
    }

    @Test
    void thePreviousPeriodIsShiftedBy52WeeksSoWeekdaysLineUp() {
        LikeForLike.Result r = LikeForLike.compare(List.of(), List.of("S1"), FROM, TO);
        assertThat(r.previousFrom()).isEqualTo(LocalDate.of(2025, 11, 3));
        assertThat(r.previousFrom().getDayOfWeek()).isEqualTo(FROM.getDayOfWeek());
        assertThat(r.previousTo()).isEqualTo(LocalDate.of(2025, 11, 9));
    }

    @Test
    void changeIsComputedOnComparableStoresOnly() {
        List<Sale> sales = new ArrayList<>();
        week(sales, "S1", FROM, 110, 7);                                    // 770 contro 700: +10,0%
        week(sales, "S1", FROM.minusDays(364), 100, 7);
        week(sales, "S2", FROM, 90, 7);                                     // 630 contro 700: -10,0%
        week(sales, "S2", FROM.minusDays(364), 100, 7);
        LikeForLike.Result r = LikeForLike.compare(sales, List.of("S2", "S1"), FROM, TO);
        assertThat(r.lines()).extracting(LikeForLike.Line::storeId).containsExactly("S1", "S2");
        assertThat(r.lines().get(0).changePct()).isEqualByComparingTo("10.0");
        assertThat(r.lines().get(1).changePct()).isEqualByComparingTo("-10.0");
        assertThat(r.lflCurrent()).isEqualByComparingTo("1400.00");
        assertThat(r.lflPrevious()).isEqualByComparingTo("1400.00");
        assertThat(r.lflChangePct()).isEqualByComparingTo("0.0");
    }

    @Test
    void aStoreClosedForWorksLastYearIsShownButNotInTheTotal() {
        List<Sale> sales = new ArrayList<>();
        week(sales, "S1", FROM, 100, 7);
        week(sales, "S1", FROM.minusDays(364), 100, 7);
        week(sales, "S3", FROM, 100, 7);
        week(sales, "S3", FROM.minusDays(364), 100, 3);                     // l'anno scorso solo 3 giorni su 7
        LikeForLike.Result r = LikeForLike.compare(sales, List.of("S1", "S3"), FROM, TO);
        LikeForLike.Line s3 = r.lines().get(1);
        assertThat(s3.comparable()).isFalse();
        assertThat(s3.changePct()).isNotNull();                              // il dato si vede, ma non conta nel totale
        assertThat(r.lflCurrent()).isEqualByComparingTo("700.00");
        assertThat(r.lflChangePct()).isEqualByComparingTo("0.0");
    }

    @Test
    void aStoreWithoutPreviousSalesHasNoChange() {
        List<Sale> sales = new ArrayList<>();
        week(sales, "S5", FROM, 100, 7);
        LikeForLike.Result r = LikeForLike.compare(sales, List.of("S5"), FROM, TO);
        assertThat(r.lines().getFirst().changePct()).isNull();
        assertThat(r.lines().getFirst().comparable()).isFalse();
        assertThat(r.lflChangePct()).isNull();
    }

    @Test
    void oneMissingDayInAMonthStillLeavesTheStoreComparable() {
        List<Sale> sales = new ArrayList<>();
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        week(sales, "S1", from, 100, 30);
        week(sales, "S1", from.minusDays(364), 100, 29);                     // 29 giorni su 30: 96,7%
        assertThat(LikeForLike.compare(sales, List.of("S1"), from, to).lines().getFirst().comparable()).isTrue();
    }

    @Test
    void anInvertedPeriodIsRejected() {
        assertThatThrownBy(() -> LikeForLike.compare(List.of(), List.of("S1"), TO, FROM)).isInstanceOf(IllegalArgumentException.class);
    }
}
