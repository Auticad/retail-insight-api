package io.github.auticad.retailapi.domain.weather;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import io.github.auticad.retailapi.util.Retry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Meteo giornaliero storico da Open-Meteo (https://open-meteo.com, dati con licenza CC BY 4.0).
 *
 * La rete è un dettaglio che la classe riceve dal costruttore: un {@code Function<URI, String>} che dato un
 * indirizzo restituisce il corpo JSON. In produzione è {@link #httpFetcher(HttpClient)}, nei test una lambda
 * che legge un file: nessun test dipende da Internet. È l'iniezione delle dipendenze, a mano.
 */
public class WeatherClient {

    /** Da citare dove i dati meteo vengono mostrati: la licenza CC BY 4.0 richiede l'attribuzione. */
    public static final String ATTRIBUTION = "Dati meteo: Open-Meteo.com (licenza CC BY 4.0)";

    static final String ARCHIVE_URL = "https://archive-api.open-meteo.com/v1/archive";
    static final int HTTP_MAX_ATTEMPTS = 3;
    static final long HTTP_INITIAL_DELAY_MS = 500;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final int ERROR_BODY_CHARS = 200;

    /** Solo i campi che servono; il resto della risposta (elevazione, unità, tempi di calcolo) viene ignorato. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(Daily daily) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Daily(List<LocalDate> time,
                 @JsonProperty("temperature_2m_max") List<Double> tempMax,
                 @JsonProperty("precipitation_sum") List<Double> rain) {
    }

    private final Function<URI, String> fetcher;
    private final ObjectMapper mapper;
    private final Map<String, Map<LocalDate, DailyWeather>> cache = new ConcurrentHashMap<>();

    public WeatherClient(Function<URI, String> fetcher, ObjectMapper mapper) {
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher obbligatorio");
        this.mapper = Objects.requireNonNull(mapper, "mapper obbligatorio");
    }

    /** Il client di produzione: HTTP vero, con nuovi tentativi su 429, 5xx e rete caduta. Un solo HttpClient, riusato per tutte le richieste. */
    public static WeatherClient openMeteo() {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return new WeatherClient(httpFetcher(http), defaultMapper());
    }

    /** ObjectMapper con le date ISO-8601 e tollerante verso i campi che il servizio potrebbe aggiungere. */
    public static ObjectMapper defaultMapper() {
        // Jackson 3 (Spring Boot 4): il supporto a java.time è incluso, non serve più registrare JavaTimeModule
        return JsonMapper.builder()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }

    public static Function<URI, String> httpFetcher(HttpClient http) {
        return httpFetcher(http, HTTP_MAX_ATTEMPTS, HTTP_INITIAL_DELAY_MS);
    }

    /**
     * GET con controllo dello stato HTTP (HttpClient non lancia eccezioni sui 4xx e 5xx) e nuovi tentativi
     * con attesa crescente solo per i casi in cui ritentare ha senso: 429 (troppe richieste), 5xx e rete caduta.
     * Un 404 o un 400 sono errori nostri: ripeterli darebbe lo stesso risultato.
     */
    public static Function<URI, String> httpFetcher(HttpClient http, int maxAttempts, long initialDelayMs) {
        Objects.requireNonNull(http, "http obbligatorio");
        return uri -> {
            try {
                return Retry.retry(() -> get(http, uri), maxAttempts, initialDelayMs,
                        WeatherClient::isRetryable, Thread::sleep);
            } catch (WeatherException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();          // chi ha interrotto il thread deve poterlo vedere
                throw new WeatherException("richiesta interrotta", WeatherException.NO_STATUS, e);
            } catch (Exception e) {
                throw new WeatherException("errore imprevisto: " + e.getMessage(), WeatherException.NO_STATUS, e);
            }
        };
    }

    private static String get(HttpClient http, URI uri) throws WeatherException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .header("Accept", "application/json")
                .timeout(REQUEST_TIMEOUT)
                .GET()
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                String body = response.body() == null ? "" : response.body();
                throw new WeatherException("HTTP " + response.statusCode() + ": "
                        + body.substring(0, Math.min(ERROR_BODY_CHARS, body.length())), response.statusCode(), null);
            }
            return response.body();
        } catch (IOException e) {
            throw new WeatherException("errore di rete (" + e.getClass().getSimpleName() + "): " + e.getMessage(),
                    WeatherException.NO_STATUS, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WeatherException("richiesta interrotta", WeatherException.NO_STATUS, e);
        }
    }

    /**
     * Ritentare ha senso per ciò che può passare da solo: servizio sovraccarico (429), guasto del server (5xx),
     * connessione caduta o scaduta (IOException). Non ha senso per un 4xx (la richiesta è sbagliata e resta tale)
     * né per un'interruzione del thread (chi l'ha interrotto vuole che ci si fermi).
     */
    private static boolean isRetryable(Exception e) {
        if (!(e instanceof WeatherException w)) {
            return false;
        }
        int status = w.getStatus();
        return status == 429 || status >= 500
                || (status == WeatherException.NO_STATUS && w.getCause() instanceof IOException);
    }

    /**
     * Meteo di ogni giorno tra from e to (estremi inclusi), in ordine di data.
     * I giorni senza dato (l'archivio ha qualche giorno di ritardo e restituisce null) vengono omessi:
     * un dato mancante non deve diventare «0 mm, nessuna pioggia».
     * I risultati sono in cache per città e periodo; la mappa restituita non è modificabile.
     */
    public Map<LocalDate, DailyWeather> daily(City city, LocalDate from, LocalDate to) {
        Objects.requireNonNull(city, "città obbligatoria");
        Objects.requireNonNull(from, "data iniziale obbligatoria");
        Objects.requireNonNull(to, "data finale obbligatoria");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la data finale " + to + " precede quella iniziale " + from);
        }
        String key = city.name() + "|" + from + "|" + to;
        return cache.computeIfAbsent(key, k -> load(city, from, to));
    }

    URI buildUri(City city, LocalDate from, LocalDate to) {
        return URI.create(ARCHIVE_URL
                + "?latitude=" + city.lat() + "&longitude=" + city.lon()
                + "&start_date=" + from + "&end_date=" + to
                + "&daily=temperature_2m_max,precipitation_sum&timezone=Europe/Rome");
    }

    private Map<LocalDate, DailyWeather> load(City city, LocalDate from, LocalDate to) {
        String json = fetcher.apply(buildUri(city, from, to));
        Daily d;
        try {
            Response response = mapper.readValue(json, Response.class);
            d = response == null ? null : response.daily();       // il JSON letterale «null» dà una risposta nulla
        } catch (JacksonException e) {
            throw new WeatherException("JSON non valido: " + e.getOriginalMessage(), WeatherException.NO_STATUS, e);
        }
        if (d == null || d.time() == null || d.tempMax() == null || d.rain() == null) {
            throw new WeatherException("risposta senza la sezione «daily»", WeatherException.NO_STATUS, null);
        }
        int n = d.time().size();
        if (d.tempMax().size() != n || d.rain().size() != n) {
            throw new WeatherException("liste di lunghezza diversa nella risposta", WeatherException.NO_STATUS, null);
        }
        Map<LocalDate, DailyWeather> out = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            LocalDate day = d.time().get(i);
            Double temp = d.tempMax().get(i);
            Double rain = d.rain().get(i);
            if (day != null && temp != null && rain != null) {
                out.put(day, new DailyWeather(temp, rain));
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
