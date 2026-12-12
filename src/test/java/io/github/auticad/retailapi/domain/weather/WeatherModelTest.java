package io.github.auticad.retailapi.domain.weather;

import io.github.auticad.retailapi.domain.model.Store;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WeatherModelTest {

    @Test
    void rainThresholdIsStrict() {
        assertFalse(new DailyWeather(10, 0.0).isRainy());
        assertFalse(new DailyWeather(10, 1.0).isRainy());       // 1,0 mm esatto: asciutto
        assertTrue(new DailyWeather(10, 1.01).isRainy());
    }

    @Test
    void cityValidatesCoordinates() {
        assertDoesNotThrow(() -> new City("Monza", 45.58, 9.27));
        assertThrows(IllegalArgumentException.class, () -> new City("X", 91, 0));
        assertThrows(IllegalArgumentException.class, () -> new City("X", 0, -181));
        assertThrows(IllegalArgumentException.class, () -> new City(" ", 0, 0));
        assertThrows(NullPointerException.class, () -> new City(null, 0, 0));
    }

    @Test
    void storeLocationsKnowTheFiveCities() {
        for (String c : new String[]{"Monza", "Lissone", "Desio", "Seregno", "Arcore"}) {
            assertTrue(StoreLocations.forStore(new Store("S", "Negozio", c, 10)).isPresent(), c);
        }
        assertEquals(45.58, StoreLocations.forStore(new Store("S1", "Monza Centro", "Monza", 100)).orElseThrow().lat());
    }

    @Test
    void unknownCityIsEmptyNotInvented() {
        assertTrue(StoreLocations.forStore(new Store("S9", "Altrove", "Bergamo", 10)).isEmpty());
    }
}
