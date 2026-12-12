package io.github.auticad.retailapi.domain.weather;

import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Nessun test usa Internet: il JSON viene da un file, la rete da un server locale su una porta libera. */
class WeatherClientTest {

    private static final City MONZA = new City("Monza", 45.58, 9.27);
    private static final LocalDate NOV_1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV_9 = LocalDate.of(2026, 11, 9);
    private static final ObjectMapper MAPPER = WeatherClient.defaultMapper();

    private HttpServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    static String fixture() {
        try (InputStream in = WeatherClientTest.class.getResourceAsStream("/weather-monza-2026-11.json")) {
            assertNotNull(in, "fixture mancante");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ----- parsing -----

    @Test
    void parsesFixtureAndSkipsDaysWithoutData() {
        WeatherClient client = new WeatherClient(uri -> fixture(), MAPPER);
        Map<LocalDate, DailyWeather> weather = client.daily(MONZA, NOV_1, NOV_9);

        assertEquals(7, weather.size());                                  // 9 giorni, ma l'8 e il 9 hanno null
        assertFalse(weather.containsKey(LocalDate.of(2026, 11, 8)));
        assertEquals(new DailyWeather(12.4, 0.0), weather.get(NOV_1));
        assertEquals(new DailyWeather(9.5, 12.8), weather.get(LocalDate.of(2026, 11, 3)));
        assertTrue(weather.get(LocalDate.of(2026, 11, 2)).isRainy());
        assertFalse(weather.get(LocalDate.of(2026, 11, 4)).isRainy());    // esattamente 1,0 mm
        assertEquals(NOV_1, weather.keySet().iterator().next());          // in ordine di data
    }

    @Test
    void returnedMapIsReadOnly() {
        Map<LocalDate, DailyWeather> weather = new WeatherClient(uri -> fixture(), MAPPER).daily(MONZA, NOV_1, NOV_9);
        assertThrows(UnsupportedOperationException.class, () -> weather.put(NOV_1, new DailyWeather(0, 0)));
    }

    @Test
    void buildsUriWithCoordinatesAndPeriod() {
        List<URI> seen = new ArrayList<>();
        new WeatherClient(uri -> {
            seen.add(uri);
            return fixture();
        }, MAPPER).daily(MONZA, NOV_1, NOV_9);

        String uri = seen.get(0).toString();
        assertTrue(uri.startsWith("https://archive-api.open-meteo.com/v1/archive?"), uri);
        assertTrue(uri.contains("latitude=45.58") && uri.contains("longitude=9.27"), uri);
        assertTrue(uri.contains("start_date=2026-11-01") && uri.contains("end_date=2026-11-09"), uri);
        assertTrue(uri.contains("daily=temperature_2m_max,precipitation_sum"), uri);
    }

    @Test
    void sameRequestIsServedFromCache() {
        AtomicInteger calls = new AtomicInteger();
        WeatherClient client = new WeatherClient(uri -> {
            calls.incrementAndGet();
            return fixture();
        }, MAPPER);
        client.daily(MONZA, NOV_1, NOV_9);
        client.daily(MONZA, NOV_1, NOV_9);
        assertEquals(1, calls.get());
        client.daily(MONZA, NOV_1, LocalDate.of(2026, 11, 7));            // periodo diverso: nuova richiesta
        assertEquals(2, calls.get());
    }

    @Test
    void ignoresUnknownFields() {
        String json = "{\"campo_nuovo\": 1, \"daily\": {\"time\": [\"2026-11-01\"], \"temperature_2m_max\": [5.0], "
                + "\"precipitation_sum\": [0.2], \"altro\": [1]}}";
        assertEquals(1, new WeatherClient(uri -> json, MAPPER).daily(MONZA, NOV_1, NOV_1).size());
    }

    // ----- risposte malformate: errori chiari, mai dati inventati -----

    @Test
    void invalidJsonBecomesWeatherException() {
        WeatherException e = assertThrows(WeatherException.class,
                () -> new WeatherClient(uri -> "<html>non json</html>", MAPPER).daily(MONZA, NOV_1, NOV_9));
        assertEquals(WeatherException.NO_STATUS, e.getStatus());
        assertTrue(e.getMessage().contains("JSON"), e.getMessage());
    }

    @Test
    void missingDailySectionIsRejected() {
        for (String json : new String[]{"{}", "null", "{\"error\": true, \"reason\": \"fuori intervallo\"}"}) {
            assertThrows(WeatherException.class,
                    () -> new WeatherClient(uri -> json, MAPPER).daily(MONZA, NOV_1, NOV_9), json);
        }
    }

    @Test
    void listsOfDifferentLengthAreRejected() {
        String json = "{\"daily\": {\"time\": [\"2026-11-01\", \"2026-11-02\"], \"temperature_2m_max\": [5.0], "
                + "\"precipitation_sum\": [0.2, 0.0]}}";
        assertThrows(WeatherException.class, () -> new WeatherClient(uri -> json, MAPPER).daily(MONZA, NOV_1, NOV_9));
    }

    @Test
    void invalidPeriodAndNullsAreRejected() {
        WeatherClient client = new WeatherClient(uri -> fixture(), MAPPER);
        assertThrows(IllegalArgumentException.class, () -> client.daily(MONZA, NOV_9, NOV_1));
        assertThrows(NullPointerException.class, () -> client.daily(null, NOV_1, NOV_9));
        assertThrows(NullPointerException.class, () -> new WeatherClient(null, MAPPER));
    }

    // ----- HTTP vero, su un server locale -----

    private static final int DROP = 0;
    private final AtomicInteger hits = new AtomicInteger();

    private String fetch(String path, int attempts) {
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
        return WeatherClient.httpFetcher(HttpClient.newHttpClient(), attempts, 1).apply(uri);
    }

    /** Il server risponde con gli stati indicati, uno per richiesta; l'ultimo vale per tutte le successive. */
    private void respond(String path, int... statuses) {
        server.createContext(path, exchange -> {
            int status = statuses[Math.min(hits.getAndIncrement(), statuses.length - 1)];
            if (status == DROP) {
                exchange.close();                                  // chiude senza rispondere: per il client è una connessione caduta
                return;
            }
            byte[] body = (status == 200 ? fixture() : "{\"error\":true}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @Test
    void httpOkReturnsBody() {
        respond("/ok", 200);
        assertTrue(fetch("/ok", 3).contains("precipitation_sum"));
        assertEquals(1, hits.get());
    }

    @Test
    void serverErrorsAreRetriedUntilSuccess() {
        respond("/flaky", 503, 500, 200);
        assertTrue(fetch("/flaky", 3).contains("daily"));
        assertEquals(3, hits.get());
    }

    @Test
    void tooManyRequestsIsRetried() {
        respond("/limit", 429, 200);
        assertNotNull(fetch("/limit", 3));
        assertEquals(2, hits.get());
    }

    @Test
    void droppedConnectionIsRetried() {
        respond("/reset", DROP, DROP, 200);
        assertTrue(fetch("/reset", 3).contains("daily"));
        assertEquals(3, hits.get());
    }

    @Test
    void clientErrorIsNotRetried() {
        respond("/missing", 404);
        WeatherException e = assertThrows(WeatherException.class, () -> fetch("/missing", 5));
        assertEquals(404, e.getStatus());
        assertEquals(1, hits.get());                                       // ripetere un 404 non lo cambia
    }

    @Test
    void persistentServerErrorGivesUpWithStatus() {
        respond("/down", 500);
        WeatherException e = assertThrows(WeatherException.class, () -> fetch("/down", 3));
        assertEquals(500, e.getStatus());
        assertEquals(3, hits.get());
        assertTrue(e.getMessage().contains("500"));
    }

    @Test
    void unreachableServerIsReportedWithoutStatus() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {                  // porta libera, poi chiusa: connessione rifiutata
            closedPort = socket.getLocalPort();
        }
        URI uri = URI.create("http://127.0.0.1:" + closedPort + "/x");
        WeatherException e = assertThrows(WeatherException.class,
                () -> WeatherClient.httpFetcher(HttpClient.newHttpClient(), 2, 1).apply(uri));
        assertEquals(WeatherException.NO_STATUS, e.getStatus());
        assertInstanceOf(IOException.class, e.getCause());
    }
}
