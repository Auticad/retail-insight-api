package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.domain.service.MonthOverMonth;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KpiSnapshotTest {

    static final YearMonth NOVEMBRE = YearMonth.of(2026, 11);

    static MonthOverMonth row(String store, int month, String revenue, String change) {
        return new MonthOverMonth(store, LocalDate.of(2026, month, 1), new BigDecimal(revenue),
                change == null ? null : new BigDecimal(change), 1);
    }

    static KpiSnapshot sample() {
        return KpiSnapshot.of(List.of(
                        row("S1", 10, "87942.67", "12.90"), row("S2", 10, "59180.00", null),
                        row("S2", 11, "57173.85", "-3.39"), row("S1", 11, "78659.48", "-10.56")),
                NOVEMBRE, Map.of("S1", "Monza Centro", "S2", "Lissone"));
    }

    @Test
    void buildsRowsByRevenueAndTheChainTotal() {
        KpiSnapshot k = sample();
        assertEquals(List.of("Monza Centro", "Lissone"), k.stores().stream().map(KpiSnapshot.Row::name).toList());
        assertEquals(new BigDecimal("135833.33"), k.total());
        // (135833,33 - 147122,67) / 147122,67
        assertEquals(new BigDecimal("-7.67"), k.totalChangePct());
        assertTrue(k.table().contains("Monza Centro | 78.659 | -10,6%"), k.table());
        assertTrue(k.table().contains("Totale catena | 135.833 | -7,7%"), k.table());
    }

    @Test
    void everyNumberInTheTableIsAllowed() {
        KpiSnapshot k = sample();
        assertEquals(List.of(), NumberGuard.unsupported(k.table(), k.numbers()));
    }

    @Test
    void withoutAPreviousMonthThereIsNoChange() {
        KpiSnapshot k = KpiSnapshot.of(List.of(row("S1", 9, "77891.45", null)), YearMonth.of(2026, 9), Map.of());
        assertNull(k.totalChangePct());
        assertTrue(k.table().contains("S1 | 77.891 | n.d."), k.table());
    }

    @Test
    void aDifferentSetOfStoresMakesTheChainChangeMeaningless() {
        KpiSnapshot k = KpiSnapshot.of(List.of(row("S1", 10, "100", null), row("S1", 11, "100", "0"),
                row("S2", 11, "50", null)), NOVEMBRE, Map.of());
        assertNull(k.totalChangePct());
    }

    @Test
    void anEmptyMonthIsAnError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> KpiSnapshot.of(List.of(), NOVEMBRE, Map.of()));
        assertTrue(e.getMessage().contains("novembre 2026"));
    }
}
