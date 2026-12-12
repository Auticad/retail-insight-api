package io.github.auticad.retailapi.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fatturato di un negozio in un mese; month è il primo giorno del mese. */
public record MonthlyRevenue(String storeId, String city, LocalDate month, BigDecimal revenue) {
}
