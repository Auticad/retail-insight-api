package io.github.auticad.retailapi.domain.weather;

/**
 * Il servizio meteo non ha risposto come previsto.
 * Unchecked: il menu la intercetta in un punto solo, e nei test si può usare senza dichiararla.
 * Il codice HTTP serve a decidere se ritentare (429 e 5xx sì, gli altri 4xx no).
 */
public class WeatherException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Valore di status quando non c'è stata una risposta HTTP (rete caduta, JSON non valido). */
    public static final int NO_STATUS = -1;

    private final int status;

    public WeatherException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
