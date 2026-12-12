package io.github.auticad.retailapi.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fatturato mensile di un negozio, variazione sul mese precedente e posizione tra i negozi di quel mese.
 * changePct è null nel primo mese di ogni negozio: non c'è un mese precedente con cui confrontarsi,
 * e «non calcolabile» non è la stessa cosa di «0%». Usare {@link #hasChange()} prima di leggerla.
 */
public record MonthOverMonth(String storeId, LocalDate month, BigDecimal revenue, BigDecimal changePct, int rank) {

    public boolean hasChange() {
        return changePct != null;
    }
}
