package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;
import io.github.auticad.retailapi.domain.weather.DailyWeather;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Incrocia le vendite con il meteo. Funzione pura: riceve vendite e meteo già pronti, non chiama né
 * la rete né il database, quindi si prova con pochi numeri calcolati a mano.
 */
public final class WeatherSalesAnalysis {

    private WeatherSalesAnalysis() {
    }

    /**
     * Confronta l'incasso medio dei giorni di pioggia con quello dei giorni asciutti.
     *
     * Si considerano i giorni del mese per cui esiste il dato meteo: un giorno senza meteo non si sa
     * se fosse piovoso o asciutto e non va contato. Un giorno con meteo ma senza vendite del negozio
     * vale zero di incasso: è un giorno in cui il negozio non ha incassato, e abbassa la media.
     */
    public static RainImpact rainImpact(Collection<Sale> sales, String storeId, YearMonth month,
                                        Map<LocalDate, DailyWeather> weather) {
        Objects.requireNonNull(sales, "vendite obbligatorie");
        Objects.requireNonNull(storeId, "negozio obbligatorio");
        Objects.requireNonNull(month, "mese obbligatorio");
        Objects.requireNonNull(weather, "meteo obbligatorio");

        Map<LocalDate, BigDecimal> revenueByDay = sales.stream()
                .filter(s -> s.storeId().equals(storeId) && YearMonth.from(s.date()).equals(month))
                .collect(Collectors.groupingBy(Sale::date,
                        Collectors.reducing(BigDecimal.ZERO, Sale::amount, BigDecimal::add)));

        BigDecimal rainyTotal = BigDecimal.ZERO;
        BigDecimal dryTotal = BigDecimal.ZERO;
        int rainyDays = 0;
        int dryDays = 0;
        for (Map.Entry<LocalDate, DailyWeather> e : weather.entrySet()) {
            if (!YearMonth.from(e.getKey()).equals(month)) {
                continue;
            }
            BigDecimal revenue = revenueByDay.getOrDefault(e.getKey(), BigDecimal.ZERO);
            if (e.getValue().isRainy()) {
                rainyTotal = rainyTotal.add(revenue);
                rainyDays++;
            } else {
                dryTotal = dryTotal.add(revenue);
                dryDays++;
            }
        }
        BigDecimal avgRainy = average(rainyTotal, rainyDays);
        BigDecimal avgDry = average(dryTotal, dryDays);
        BigDecimal difference = rainyDays > 0 && dryDays > 0
                ? KpiCalculator.percentuale(avgRainy.subtract(avgDry), avgDry)
                : BigDecimal.ZERO.setScale(2);
        return new RainImpact(storeId, month, rainyDays, dryDays, avgRainy, avgDry, difference);
    }

    private static BigDecimal average(BigDecimal total, int days) {
        return days == 0
                ? BigDecimal.ZERO.setScale(2)
                : total.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
    }
}
