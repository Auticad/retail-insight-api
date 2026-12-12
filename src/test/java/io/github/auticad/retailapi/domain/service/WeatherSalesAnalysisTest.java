package io.github.auticad.retailapi.domain.service;

import io.github.auticad.retailapi.domain.model.Sale;
import io.github.auticad.retailapi.domain.weather.DailyWeather;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dataset costruito a mano per il negozio S1, novembre 2026:
 * <pre>
 * giorno  meteo       incasso S1
 * 01      asciutto     80,00   (2 x 40)
 * 02      pioggia      70,00   (40 + 30, due vendite lo stesso giorno)
 * 03      pioggia     100,00
 * 04      asciutto      0,00   (nessuna vendita: conta come zero)
 * 05      asciutto     60,00
 * 06      pioggia       0,00
 * 07      asciutto     20,00
 * 08      senza meteo  500,00  (va ignorato: non si sa se piovesse)
 * </pre>
 * Pioggia: 170 / 3 = 56,67. Asciutto: 160 / 4 = 40,00. Differenza: (56,67 - 40) / 40 = +41,68%.
 * Le vendite di S2 e di ottobre non devono entrare nel calcolo.
 */
class WeatherSalesAnalysisTest {

    private static final YearMonth NOV = YearMonth.of(2026, 11);

    private static Sale sale(String store, String date, int qty, String price) {
        return new Sale(store, "FE-01", LocalDate.parse(date), qty, new BigDecimal(price));
    }

    private static List<Sale> sales() {
        return List.of(
                sale("S1", "2026-11-01", 2, "40.00"),
                sale("S1", "2026-11-02", 1, "40.00"),
                sale("S1", "2026-11-02", 3, "10.00"),
                sale("S1", "2026-11-03", 1, "100.00"),
                sale("S1", "2026-11-05", 3, "20.00"),
                sale("S1", "2026-11-07", 1, "20.00"),
                sale("S1", "2026-11-08", 5, "100.00"),       // giorno senza meteo
                sale("S2", "2026-11-03", 9, "99.00"),        // altro negozio
                sale("S1", "2026-10-02", 9, "99.00"));       // altro mese
    }

    private static Map<LocalDate, DailyWeather> weather() {
        Map<LocalDate, DailyWeather> w = new TreeMap<>();
        double[] rain = {0.0, 5.2, 12.8, 1.0, 0.4, 3.1, 0.0};
        for (int i = 0; i < rain.length; i++) {
            w.put(LocalDate.of(2026, 11, i + 1), new DailyWeather(10, rain[i]));
        }
        w.put(LocalDate.of(2026, 10, 30), new DailyWeather(10, 20.0));    // fuori mese: ignorato
        return w;
    }

    @Test
    void comparesRainyAndDryDays() {
        RainImpact r = WeatherSalesAnalysis.rainImpact(sales(), "S1", NOV, weather());

        assertEquals("S1", r.storeId());
        assertEquals(NOV, r.month());
        assertEquals(3, r.rainyDays());
        assertEquals(4, r.dryDays());
        assertEquals(new BigDecimal("56.67"), r.avgRainyRevenue());
        assertEquals(new BigDecimal("40.00"), r.avgDryRevenue());
        assertEquals(new BigDecimal("41.68"), r.differencePct());
        assertTrue(r.comparable());
    }

    @Test
    void daysWithoutSalesCountAsZero() {
        // senza i giorni a zero (04 e 06) le medie sarebbero 85 e 53,33:
        RainImpact r = WeatherSalesAnalysis.rainImpact(sales(), "S1", NOV, weather());
        assertTrue(r.avgRainyRevenue().compareTo(new BigDecimal("85")) < 0);
        assertTrue(r.avgDryRevenue().compareTo(new BigDecimal("53")) < 0);
    }

    @Test
    void negativeDifferenceWhenRainHurts() {
        List<Sale> s = List.of(sale("S1", "2026-11-01", 1, "100.00"), sale("S1", "2026-11-02", 1, "50.00"));
        Map<LocalDate, DailyWeather> w = Map.of(
                LocalDate.of(2026, 11, 1), new DailyWeather(10, 0),
                LocalDate.of(2026, 11, 2), new DailyWeather(10, 8));
        RainImpact r = WeatherSalesAnalysis.rainImpact(s, "S1", NOV, w);
        assertEquals(new BigDecimal("-50.00"), r.differencePct());
    }

    @Test
    void notComparableWithoutBothKindsOfDay() {
        Map<LocalDate, DailyWeather> onlyDry = Map.of(LocalDate.of(2026, 11, 1), new DailyWeather(10, 0));
        RainImpact r = WeatherSalesAnalysis.rainImpact(sales(), "S1", NOV, onlyDry);
        assertFalse(r.comparable());
        assertEquals(0, r.rainyDays());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.differencePct()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.avgRainyRevenue()));
    }

    @Test
    void emptyWeatherAndUnknownStoreGiveNoDays() {
        RainImpact noWeather = WeatherSalesAnalysis.rainImpact(sales(), "S1", NOV, Map.of());
        assertEquals(0, noWeather.rainyDays() + noWeather.dryDays());
        assertFalse(noWeather.comparable());

        RainImpact unknown = WeatherSalesAnalysis.rainImpact(sales(), "S99", NOV, weather());
        assertEquals(3, unknown.rainyDays());                                   // i giorni ci sono: gli incassi sono zero
        assertEquals(0, BigDecimal.ZERO.compareTo(unknown.avgRainyRevenue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(unknown.differencePct()));    // 0 su 0: nessuna divisione
    }

    @Test
    void rejectsNulls() {
        assertThrows(NullPointerException.class, () -> WeatherSalesAnalysis.rainImpact(null, "S1", NOV, weather()));
        assertThrows(NullPointerException.class, () -> WeatherSalesAnalysis.rainImpact(sales(), null, NOV, weather()));
        assertThrows(NullPointerException.class, () -> WeatherSalesAnalysis.rainImpact(sales(), "S1", null, weather()));
        assertThrows(NullPointerException.class, () -> WeatherSalesAnalysis.rainImpact(sales(), "S1", NOV, null));
    }
}
