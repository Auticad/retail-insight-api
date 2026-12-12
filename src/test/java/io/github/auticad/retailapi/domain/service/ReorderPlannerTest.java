package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.model.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReorderPlannerTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 10);       // finestra di 10 giorni

    private static Product product(String sku, int stock) {
        return new Product(sku, "Prodotto " + sku, "basic", new BigDecimal("10.00"), new BigDecimal("4.00"), stock);
    }

    private static Sale sale(String sku, String date, int qty) {
        return new Sale("S1", sku, LocalDate.parse(date), qty, new BigDecimal("10.00"));
    }

    @Test
    void coverageAndOrderQuantityAreComputedFromTheWindowAverage() {
        // 20 pezzi in 10 giorni = 2 al giorno; 10 pezzi in magazzino = 5 giorni di scorta
        List<ReorderPlanner.Line> lines = ReorderPlanner.plan(List.of(sale("A", "2026-11-03", 12), sale("A", "2026-11-09", 8)),
                List.of(product("A", 10)), FROM, TO, 14);
        ReorderPlanner.Line a = lines.getFirst();
        assertThat(a.sold()).isEqualTo(20);
        assertThat(a.dailyAverage()).isEqualByComparingTo("2.00");
        assertThat(a.coverageDays()).isEqualByComparingTo("5.0");
        assertThat(a.toOrder()).isEqualTo(18);                              // 14 giorni x 2 = 28, ne servono 18 in più
        assertThat(a.status()).isEqualTo(ReorderPlanner.Status.URGENTE);    // meno di 7 giorni
    }

    @Test
    void salesOutsideTheWindowAreIgnored() {
        List<ReorderPlanner.Line> lines = ReorderPlanner.plan(List.of(sale("A", "2026-10-31", 50), sale("A", "2026-11-11", 50)),
                List.of(product("A", 10)), FROM, TO, 14);
        assertThat(lines.getFirst().sold()).isZero();
        assertThat(lines.getFirst().status()).isEqualTo(ReorderPlanner.Status.SENZA_VENDITE);
        assertThat(lines.getFirst().coverageDays()).isNull();
    }

    @Test
    void plentyOfStockOrdersNothing() {
        List<ReorderPlanner.Line> lines = ReorderPlanner.plan(List.of(sale("A", "2026-11-05", 10)), List.of(product("A", 500)), FROM, TO, 14);
        assertThat(lines.getFirst().toOrder()).isZero();
        assertThat(lines.getFirst().status()).isEqualTo(ReorderPlanner.Status.OK);
    }

    @Test
    void betweenSevenDaysAndTheTargetIsAttention() {
        // 1 pezzo al giorno, 10 in magazzino = 10 giorni: non urgente ma sotto i 14 voluti
        List<ReorderPlanner.Line> lines = ReorderPlanner.plan(List.of(sale("A", "2026-11-05", 10)), List.of(product("A", 10)), FROM, TO, 14);
        assertThat(lines.getFirst().status()).isEqualTo(ReorderPlanner.Status.ATTENZIONE);
        assertThat(lines.getFirst().toOrder()).isEqualTo(4);
    }

    @Test
    void theLowestCoverageComesFirstAndProductsWithoutSalesLast() {
        List<ReorderPlanner.Line> lines = ReorderPlanner.plan(List.of(sale("A", "2026-11-05", 10), sale("B", "2026-11-05", 10)),
                List.of(product("Z", 5), product("A", 100), product("B", 3)), FROM, TO, 14);
        assertThat(lines).extracting(ReorderPlanner.Line::sku).containsExactly("B", "A", "Z");
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThatThrownBy(() -> ReorderPlanner.plan(List.of(), List.of(), TO, FROM, 14)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReorderPlanner.plan(List.of(), List.of(), FROM, TO, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
