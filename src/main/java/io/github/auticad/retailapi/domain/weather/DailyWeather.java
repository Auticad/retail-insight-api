package io.github.auticad.retailapi.domain.weather;

/**
 * Meteo di un giorno: temperatura massima in °C e pioggia totale in mm.
 * Un giorno è «di pioggia» solo se supera la soglia: 1,0 mm esatto conta come asciutto,
 * perché al di sotto di quel valore la rugiada e le gocce isolate non cambiano il comportamento di chi compra.
 */
public record DailyWeather(double tempMax, double rainMm) {

    public static final double RAIN_THRESHOLD_MM = 1.0;

    public boolean isRainy() {
        return rainMm > RAIN_THRESHOLD_MM;
    }
}
