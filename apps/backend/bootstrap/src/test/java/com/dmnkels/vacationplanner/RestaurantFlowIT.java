package com.dmnkels.vacationplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Restaurants in der Nähe (#24): Overpass wird nur vom Backend gefragt (hier ein Stub im Test), die Liste ist nach
 * Entfernung sortiert und weist OpenStreetMap aus, dieselbe Anfrage am selben Tag fragt den Dienst kein zweites Mal,
 * und fällt der Dienst aus, gibt es einen Hinweis – die Reise selbst bleibt nutzbar.
 */
@Testcontainers
@SpringBootTest
class RestaurantFlowIT {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("vacation")
            .withUsername("vacation")
            .withPassword("vacation");

    /** Stub für Overpass und Open-Meteo; muss laufen, bevor der Kontext die URLs liest. */
    static final StubServer STUB = new StubServer();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.integrations.overpass.base-url", () -> STUB.baseUrl() + "/interpreter");
        registry.add("app.integrations.overpass.fallback-url", () -> ""); // der Test darf nicht ins Internet
        registry.add("app.integrations.open-meteo.base-url", STUB::baseUrl);
    }

    @AfterAll
    static void stopStub() {
        STUB.stop();
    }

    @Autowired
    WebApplicationContext ctx;

    @Autowired
    JdbcTemplate jdbc;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Koordinaten, für die der Stub Overpass mit 500 antwortet. */
    private static final String KAPUTTER_ORT = "?lat=40.0&lon=10.0";
    private static final String LISSABON = "?lat=38.7167&lon=-9.1333";

    MockMvc mvc;

    private final UUID owner = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        // Jeder Test startet kalt: die lokale Datenbank bleibt zwischen Läufen stehen, der Zwischenspeicher vom
        // letzten Lauf darf nicht die Dienst-Abfrage ersetzen, auf die die Tests zählen.
        jdbc.update("delete from integrations.overpass_cache");
        STUB.reset();
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt()) korrekt authentifiziert.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
    }

    @Test
    void listeKommtSortiertMitHerkunftUndBleibtEinTagGespeichert() throws Exception {
        String first = mvc.perform(get("/api/v1/restaurants" + LISSABON).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn().getResponse().getContentAsString();
        JsonNode body = JSON.readTree(first);
        if ("loading".equals(body.path("status").asText())) {
            assertThat(body.path("retryAfterSeconds").asInt()).isPositive();
            assertThat(body.path("items")).isEmpty();
        }
        JsonNode ready = awaitReady(LISSABON);

        assertThat(ready.path("status").asText()).isEqualTo("ready");
        assertThat(ready.path("stale").asBoolean()).isFalse();
        assertThat(ready.path("zone").asText()).isEqualTo("Europe/Lisbon");
        assertThat(ready.path("localTime").asText()).matches("\\d{2}:\\d{2}");
        assertThat(ready.path("radiusM").asInt()).isEqualTo(1000);
        JsonNode items = ready.path("items");
        assertThat(items).hasSize(3);
        assertThat(items.get(0).path("name").asText()).isEqualTo("Snack Bar B");
        assertThat(items.get(1).path("name").asText()).isEqualTo("Tasca do Kiko");
        assertThat(items.get(2).path("name").asText()).isEqualTo("Pizza Roma");
        for (int i = 1; i < items.size(); i++) {
            assertThat(items.get(i).path("distanceM").asInt()).isGreaterThan(items.get(i - 1).path("distanceM").asInt());
        }
        JsonNode kiko = items.get(1);
        assertThat(kiko.path("kind").asText()).isEqualTo("RESTAURANT");
        assertThat(kiko.path("cuisineLabel").asText()).isEqualTo("portugiesisch");
        assertThat(kiko.path("openingHours").asText()).startsWith("Mo-Fr 12:00");
        assertThat(kiko.path("openNow").isBoolean()).isTrue();
        assertThat(kiko.path("mapUrl").asText()).isEqualTo("https://www.openstreetmap.org/node/111");
        assertThat(items.get(2).path("mapUrl").asText()).isEqualTo("https://www.openstreetmap.org/way/333");
        assertThat(items.get(0).path("kindLabel").asText()).isEqualTo("Imbiss");
        assertThat(ready.path("total").asInt()).isEqualTo(3);
        assertThat(ready.path("source").path("attribution").asText()).isEqualTo("© OpenStreetMap-Mitwirkende");
        assertThat(ready.path("source").path("license").asText()).isEqualTo("ODbL");

        // dieselbe Anfrage am selben Tag: gleicher Stand, keine zweite Dienst_abfrage (Abnahmekriterium)
        JsonNode again = awaitReady(LISSABON);
        assertThat(again.path("fetchedAt").asText()).isEqualTo(ready.path("fetchedAt").asText());
        assertThat(STUB.hits("38.716700,-9.133300")).isEqualTo(1);

        // anderer Umkreis am selben Ort ist eine andere Anfrage
        JsonNode wider = awaitReady(LISSABON + "&radius=2000");
        assertThat(wider.path("radiusM").asInt()).isEqualTo(2000);
        assertThat(STUB.hits("38.716700,-9.133300")).isEqualTo(2);
    }

    @Test
    void filterNachKuecheUndJetztGeoeffnet() throws Exception {
        awaitReady(LISSABON);

        JsonNode open = awaitReady(LISSABON + "&open=true");
        assertThat(open.path("items").size()).isPositive();
        for (JsonNode item : open.path("items")) {
            assertThat(item.path("openNow").asBoolean()).isTrue();
        }
        assertThat(open.path("total").asInt()).as("Treffer im Umkreis unabhängig vom Filter").isEqualTo(3);

        mvc.perform(get("/api/v1/restaurants" + LISSABON + "&cuisine=italian").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Pizza Roma"))
                .andExpect(jsonPath("$.items[0].cuisines").value(hasItem("italian")));
    }

    @Test
    void dienstNichtErreichbarGibtHinweisUndDieReiseBleibtNutztbar() throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        String body = null;
        int code = 200;
        while (System.currentTimeMillis() < deadline) {
            var result = mvc.perform(get("/api/v1/restaurants" + KAPUTTER_ORT).with(as(owner))).andReturn().getResponse();
            code = result.getStatus();
            body = result.getContentAsString();
            if (code == 503) {
                break;
            }
            Thread.sleep(200);
        }
        assertThat(code).as("kein Dienst, kein alter Stand → 503, Antwort: %s", body).isEqualTo(503);
        JsonNode problem = JSON.readTree(body);
        assertThat(problem.path("title").asText()).isEqualTo("Dienst nicht erreichbar");
        assertThat(problem.path("error").asText()).isEqualTo("restaurants_unavailable");
        assertThat(problem.path("detail").asText()).contains("OpenStreetMap ist gerade überlastet");

        // Karenzzeit: die nächste Frage erreicht den Dienst nicht noch einmal
        mvc.perform(get("/api/v1/restaurants" + KAPUTTER_ORT).with(as(owner)))
                .andExpect(status().isServiceUnavailable());
        assertThat(STUB.hits("40.000000,10.000000")).isEqualTo(1);

        // der Rest der Reise ist unberührt
        mvc.perform(get("/api/v1/trips").with(as(owner))).andExpect(status().isOk());
    }

    @Test
    void ungueltigeParameterUndAnmeldung() throws Exception {
        int hitsBefore = STUB.totalHits();
        mvc.perform(get("/api/v1/restaurants?lat=95&lon=-9.1333").with(as(owner)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("Koordinaten")));
        mvc.perform(get("/api/v1/restaurants?lat=38.7167&lon=-9.1333&radius=50").with(as(owner)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Umkreis")));
        mvc.perform(get("/api/v1/restaurants?lat=38.7167&lon=-9.1333&radius=5001").with(as(owner)))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/restaurants?lat=abc&lon=-9.1333").with(as(owner)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/restaurants?lon=-9.1333").with(as(owner)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/restaurants" + LISSABON))
                .andExpect(status().isUnauthorized());
        assertThat(STUB.totalHits()).as("ungültige Aufrufe erreichen den Dienst nie").isEqualTo(hitsBefore);
    }

    /** Fragt, bis der Dienst nicht mehr „loading“ ist (das Holen läuft im Hintergrund-Thread). */
    private JsonNode awaitReady(String query) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        JsonNode body = JSON.createObjectNode();
        do {
            String raw = mvc.perform(get("/api/v1/restaurants" + query).with(as(owner)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            body = JSON.readTree(raw);
            if (!"loading".equals(body.path("status").asText())) {
                return body;
            }
            Thread.sleep(200);
        } while (System.currentTimeMillis() < deadline);
        throw new AssertionError("Liste wurde nicht fertig geladen: " + body);
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    /** Overpass und Open-Meteo in einem: zählt die Anfragen je Koordinate, 40.0/10.0 liefert absichtlich einen Fehler. */
    static final class StubServer {
        private static final String LISBON_BODY = """
                {"elements":[
                  {"type":"node","id":111,"lat":38.7172,"lon":-9.1340,
                   "tags":{"name":"Tasca do Kiko","amenity":"restaurant","cuisine":"portuguese",
                           "opening_hours":"Mo-Fr 12:00-15:00, 18:30-21:30; Sa 12:00-16:00","addr:street":"Rua do Ouro","addr:housenumber":"12"}},
                  {"type":"way","id":333,"center":{"lat":38.7180,"lon":-9.1310},
                   "tags":{"name":"Pizza Roma","amenity":"restaurant","cuisine":"italian;pizza","opening_hours":"Mo-Su 11:00-23:00"}},
                  {"type":"node","id":777,"lat":38.7165,"lon":-9.1335,
                   "tags":{"name":"Snack Bar B","amenity":"fast_food","cuisine":"burger","opening_hours":"24/7"}},
                  {"type":"node","id":444,"lat":38.7160,"lon":-9.1330,"tags":{"amenity":"restaurant"}},
                  {"type":"node","id":555,"lat":38.7160,"lon":-9.1330,"tags":{"name":"Farmácia","amenity":"pharmacy"}}
                ]}
                """;

        private final HttpServer server;
        private final Map<String, AtomicInteger> hits = new ConcurrentHashMap<>();

        StubServer() {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException("Stub-Server startet nicht", e);
            }
            server.createContext("/interpreter", this::overpass);
            server.createContext("/v1/forecast", exchange -> respond(exchange, 200, "{\"timezone\":\"Europe/Lisbon\"}"));
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        int hits(String latLon) {
            AtomicInteger count = hits.get(latLon);
            return count == null ? 0 : count.get();
        }

        void reset() {
            hits.clear();
        }

        int totalHits() {
            return hits.values().stream().mapToInt(AtomicInteger::get).sum();
        }

        void stop() {
            server.stop(0);
        }

        private void overpass(HttpExchange exchange) throws IOException {
            String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String query = URLDecoder.decode(form, StandardCharsets.UTF_8);
            java.util.regex.Matcher around = java.util.regex.Pattern
                    .compile("around:\\d+,(-?[\\d.]+),(-?[\\d.]+)").matcher(query);
            String latLon = around.find() ? around.group(1) + "," + around.group(2) : "?";
            hits.computeIfAbsent(latLon, k -> new AtomicInteger()).incrementAndGet();
            String userAgent = exchange.getRequestHeaders().getFirst("User-Agent");
            if (userAgent == null || !userAgent.startsWith("vacation-planner/")) {
                respond(exchange, 400, "{\"error\":\"kein User-Agent\"}");
            } else if (latLon.startsWith("40.000000")) {
                respond(exchange, 500, "{\"remark\":\"runtime error: Query ran out of memory\"}");
            } else {
                respond(exchange, 200, LISBON_BODY);
            }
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
