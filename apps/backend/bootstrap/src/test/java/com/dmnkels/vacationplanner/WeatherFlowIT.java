package com.dmnkels.vacationplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Wetter pro Reisetag (#25): das Backend fragt Open-Meteo (hier ein Stub), die Tagesvorhersage trägt ihren Abrufzeitpunkt,
 * innerhalb von 15 Minuten kommt keine zweite Abfrage, „Aktualisieren“ erzwingt sie, fällt der Dienst aus, bleiben die
 * letzten Werte mit Hinweis stehen, und ohne Werte gibt es einen 503-Hinweis. Klima kommt aus dem Archiv.
 *
 * <p>Feste Reihenfolge: Der Ausfall-Test öffnet den CircuitBreaker des Stub-Servers, deshalb läuft er zuletzt.
 */
@Testcontainers
@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WeatherFlowIT {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("vacation")
            .withUsername("vacation")
            .withPassword("vacation");

    /** Stub für Open-Meteo (Vorhersage und Archiv); muss laufen, bevor der Kontext die URLs liest. */
    static final StubServer STUB = new StubServer();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.integrations.open-meteo.base-url", STUB::baseUrl);
        registry.add("app.integrations.open-meteo.archive-base-url", STUB::baseUrl);
    }

    @AfterAll
    static void stopStub() {
        STUB.stop();
    }

    @Autowired
    WebApplicationContext ctx;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Jeder Test benutzt eigene Koordinaten: der Wetter-Cache lebt im Anwendungskontext, den die Tests teilen. */
    private static final String FERRAGUDO = "?lat=37.1187&lon=-8.5186";
    private static final String KAPUTTER_ORT = "?lat=41.1496&lon=-8.6111";
    private static final String PORTO = "?lat=41.1579&lon=-8.6291";

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        STUB.reset();
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
    }

    @Test
    @Order(1)
    void tagesvorhersageTraegtIhrenStandUndAktualisierenHoltNeue() throws Exception {
        LocalDate today = LocalDate.now();
        String range = "&start=" + today + "&end=" + today.plusDays(2);

        JsonNode first = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + FERRAGUDO + range).with(as(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn().getResponse().getContentAsString());

        assertThat(first.path("status").asText()).isEqualTo("ready");
        assertThat(first.path("stale").asBoolean()).isFalse();
        assertThat(first.path("fetchedAt").asText()).isNotBlank();
        assertThat(first.path("horizonEnd").asText()).isEqualTo(today.plusDays(15).toString());
        assertThat(first.path("timezone").asText()).isEqualTo("Europe/Lisbon");
        JsonNode days = first.path("days");
        assertThat(days).hasSize(3);
        assertThat(days.get(0).path("date").asText()).isEqualTo(today.toString());
        assertThat(days.get(0).path("maxTempC").asDouble()).isEqualTo(18.5);
        assertThat(days.get(0).path("minTempC").asDouble()).isEqualTo(11.2);
        assertThat(days.get(0).path("rainChance").asInt()).isEqualTo(10);
        assertThat(days.get(0).path("windSpeedKmh").asDouble()).isEqualTo(14.0);
        assertThat(days.get(0).path("precipitationMm").asDouble()).isZero();
        assertThat(STUB.forecastHits("37.12,-8.52")).isEqualTo(1);

        // Zeitraum, der hinter dem Vorhersagefenster liegt: keine Tage, aber Stand und Horizont
        JsonNode later = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + FERRAGUDO + "&start=" + today.plusDays(40) + "&end=" + today.plusDays(42))
                .with(as(UUID.randomUUID()))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(later.path("days")).isEmpty();
        assertThat(later.path("horizonEnd").asText()).isEqualTo(today.plusDays(15).toString());
        assertThat(STUB.forecastHits("37.12,-8.52")).isEqualTo(1);

        // innerhalb von 15 Minuten: gleicher Stand, keine zweite Abfrage (Abnahmekriterium)
        JsonNode again = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + FERRAGUDO + range).with(as(UUID.randomUUID())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(again.path("fetchedAt").asText()).isEqualTo(first.path("fetchedAt").asText());
        assertThat(STUB.forecastHits("37.12,-8.52")).isEqualTo(1);

        // Aktualisieren umgeht den Cache
        JsonNode refreshed = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + FERRAGUDO + range + "&refresh=true").with(as(UUID.randomUUID())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(refreshed.path("stale").asBoolean()).isFalse();
        assertThat(STUB.forecastHits("37.12,-8.52")).isEqualTo(2);
    }

    @Test
    @Order(4)
    void dienstAusfallLaesstLetzteWerteMitHinweisStehen() throws Exception {
        LocalDate today = LocalDate.now();
        String range = "&start=" + today + "&end=" + today;
        JsonNode first = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + PORTO + range).with(as(UUID.randomUUID())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        // Ohne Aktualisieren bleibt der frische Stand aus dem Zwischenspeicher; Aktualisieren fragt den (jetzt gestörten) Dienst
        JsonNode cached = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + PORTO + range).with(as(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stale").value(false))
                .andReturn().getResponse().getContentAsString());
        assertThat(cached.path("fetchedAt").asText()).isEqualTo(first.path("fetchedAt").asText());
        assertThat(STUB.forecastHits("41.16,-8.63")).isEqualTo(1);

        STUB.failForecast = true;
        JsonNode stale = JSON.readTree(mvc.perform(get("/api/v1/weather/daily" + PORTO + range + "&refresh=true").with(as(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stale").value(true))
                .andReturn().getResponse().getContentAsString());
        assertThat(stale.path("hint").asText()).contains("zuletzt geladenen");
        assertThat(stale.path("fetchedAt").asText()).isEqualTo(first.path("fetchedAt").asText());
        assertThat(stale.path("days")).hasSize(1);
        assertThat(STUB.forecastHits("41.16,-8.63")).isGreaterThan(1);

        // ohne je geladene Werte: 503 mit Hinweis statt Fehlerseite
        mvc.perform(get("/api/v1/weather/daily" + KAPUTTER_ORT + range).with(as(UUID.randomUUID())))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("weather_unavailable"))
                .andExpect(jsonPath("$.detail", containsString("Wetterdienst")));
    }

    @Test
    @Order(2)
    void klimaMitteltDieLetztenJahreUndBleibtEinTagGespeichert() throws Exception {
        LocalDate start = LocalDate.now().plusDays(60);
        String query = "?lat=37.0194&lon=-7.9304&start=" + start + "&end=" + start.plusDays(2);

        JsonNode climate = JSON.readTree(mvc.perform(get("/api/v1/weather/climate" + query).with(as(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(climate.path("years").asInt()).isEqualTo(3);
        assertThat(climate.path("totalDays").asInt()).isEqualTo(3);
        assertThat(climate.path("avgMaxC").asDouble()).isEqualTo(26.0);
        assertThat(climate.path("avgMinC").asDouble()).isEqualTo(17.0);
        assertThat(climate.path("rainyDays").asDouble()).isEqualTo(1.0);
        assertThat(climate.path("fetchedAt").asText()).isNotBlank();
        assertThat(STUB.archiveHits.get()).isEqualTo(3);

        mvc.perform(get("/api/v1/weather/climate" + query).with(as(UUID.randomUUID()))).andExpect(status().isOk());
        assertThat(STUB.archiveHits.get()).isEqualTo(3);
    }

    @Test
    @Order(3)
    void ungueltigeEingabenWerdenAbgewiesen() throws Exception {
        LocalDate today = LocalDate.now();
        mvc.perform(get("/api/v1/weather/daily?lat=95&lon=0&start=" + today + "&end=" + today).with(as(UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/weather/daily?lat=37&lon=-8&start=" + today.plusDays(1) + "&end=" + today).with(as(UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/weather/daily?lat=37&lon=-8&start=kein-datum&end=" + today).with(as(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        assertThat(STUB.totalHits()).isZero();
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    /** Open-Meteo (Vorhersage + Archiv) in einem: zählt Anfragen, verlangt den User-Agent, 41.1496/41.1579 liefern ab Schalter Fehler. */
    private static final class StubServer {
        private final HttpServer server;
        private final Map<String, AtomicInteger> forecastHits = new ConcurrentHashMap<>();
        final AtomicInteger archiveHits = new AtomicInteger();
        final AtomicReference<String> userAgent = new AtomicReference<>();
        volatile boolean failForecast;
        volatile boolean failArchive;

        StubServer() {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException("Stub-Server startet nicht", e);
            }
            server.createContext("/v1/forecast", this::forecast);
            server.createContext("/v1/archive", this::archive);
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        int forecastHits(String latLon) {
            AtomicInteger count = forecastHits.get(latLon);
            return count == null ? 0 : count.get();
        }

        int totalHits() {
            return archiveHits.get() + forecastHits.values().stream().mapToInt(AtomicInteger::get).sum();
        }

        void reset() {
            forecastHits.clear();
            archiveHits.set(0);
            failForecast = false;
            failArchive = false;
        }

        void stop() {
            server.stop(0);
        }

        private void forecast(HttpExchange exchange) throws IOException {
            Map<String, String> query = query(exchange);
            String key = String.format(java.util.Locale.ROOT, "%.2f,%.2f", Double.parseDouble(query.get("latitude")),
                    Double.parseDouble(query.get("longitude")));
            forecastHits.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            if (userAgent.get() == null || !userAgent.get().startsWith("vacation-planner/")) {
                respond(exchange, 400, "{\"error\":\"kein User-Agent\"}");
            } else if (failForecast || key.equals("41.15,-8.61")) {
                respond(exchange, 500, "{\"error\":\"kaputt\"}");
            } else {
                respond(exchange, 200, forecastBody());
            }
        }

        /** 16 Tage ab heute; der erste Tag trägt feste Werte, an denen die Tests die Zuordnung prüfen. */
        private static String forecastBody() {
            LocalDate today = LocalDate.now();
            List<LocalDate> dates = List.copyOf(java.util.stream.Stream.iterate(today, d -> d.plusDays(1)).limit(16).toList());
            return """
                    {"latitude":37.1187,"longitude":-8.5186,"timezone":"Europe/Lisbon","daily":{
                      "time":[%s],
                      "weather_code":[%s],
                      "temperature_2m_max":[%s],
                      "temperature_2m_min":[%s],
                      "precipitation_sum":[%s],
                      "precipitation_probability_max":[%s],
                      "wind_speed_10m_max":[%s]}}
                    """.formatted(
                    join(dates.stream().map(d -> "\"" + d + "\"").toList()),
                    join(dates.stream().map(d -> "1").toList()),
                    join(dates.stream().map(d -> d.equals(today) ? "18.5" : "17.0").toList()),
                    join(dates.stream().map(d -> d.equals(today) ? "11.2" : "10.0").toList()),
                    join(dates.stream().map(d -> "0.0").toList()),
                    join(dates.stream().map(d -> d.equals(today) ? "10" : "20").toList()),
                    join(dates.stream().map(d -> d.equals(today) ? "14.0" : "11.0").toList()));
        }

        private void archive(HttpExchange exchange) throws IOException {
            archiveHits.incrementAndGet();
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            if (failArchive) {
                respond(exchange, 500, "{\"error\":\"kaputt\"}");
                return;
            }
            // drei Tage je Jahr: Tage 1 und 2 trocken (26/17), Tag 3 Regen (26/17) → 1 Regentag je Zeitraum
            String body = """
                    {"daily":{"time":["2025-07-10","2025-07-11","2025-07-12"],
                      "temperature_2m_max":[26.0,26.0,26.0],"temperature_2m_min":[17.0,17.0,17.0],
                      "precipitation_sum":[0.0,0.2,4.0]}}
                    """;
            respond(exchange, 200, body);
        }

        private static String join(List<String> values) {
            return String.join(",", values);
        }

        private static Map<String, String> query(HttpExchange exchange) {
            Map<String, String> result = new java.util.HashMap<>();
            String raw = exchange.getRequestURI().getRawQuery();
            if (raw == null) {
                return result;
            }
            for (String pair : raw.split("&")) {
                String[] parts = pair.split("=", 2);
                result.put(parts[0], parts.length > 1 ? parts[1] : "");
            }
            return result;
        }

        private static void respond(HttpExchange exchange, int status, String body) throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        }
    }
}
