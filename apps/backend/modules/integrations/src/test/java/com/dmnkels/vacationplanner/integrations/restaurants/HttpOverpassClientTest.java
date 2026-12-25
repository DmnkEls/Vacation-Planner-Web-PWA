package com.dmnkels.vacationplanner.integrations.restaurants;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Overpass-Aufruf: POST mit User-Agent; schweigt oder scheitert ein Server, springt der andere ein. */
@Timeout(20)
class HttpOverpassClientTest {

    private static final String PRIMARY = "https://overpass.example/api/interpreter";
    private static final String FALLBACK = "https://mirror.example/api/interpreter";

    private record Sut(HttpOverpassClient client, MockRestServiceServer server) {
    }

    private static Sut sut() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Sut(new HttpOverpassClient(URI.create(PRIMARY), null, "vacation-planner/test", builder), server);
    }

    @Test
    void fragtMitUserAgentUndKodierterAbfrage() {
        Sut sut = sut();
        sut.server().expect(requestTo(PRIMARY))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("User-Agent", "vacation-planner/test"))
                .andExpect(request -> {
                    String form = request.getBody().toString();
                    String query = URLDecoder.decode(form, StandardCharsets.UTF_8);
                    assertThat(form).startsWith("data=");
                    assertThat(query).contains("[out:json]").contains("(around:1000,38.716700,-9.133300)")
                            .contains("restaurant|fast_food|cafe").contains("out center");
                })
                .andRespond(withSuccess("{\"elements\":[]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchFood(38.7167, -9.1333, 1000)).isEqualTo("{\"elements\":[]}");
        sut.server().verify();
    }

    @Test
    void orteFuerAktivitaetenFragenMuseenParksUndCoAb() {
        Sut sut = sut();
        sut.server().expect(requestTo(PRIMARY))
                .andExpect(request -> {
                    String query = URLDecoder.decode(request.getBody().toString(), StandardCharsets.UTF_8);
                    assertThat(query).contains("museum|gallery").contains("viewpoint").contains("place_of_worship")
                            .contains("(around:2000,38.716700,-9.133300)").contains("out center");
                    assertThat(query).doesNotContain("%1$");
                })
                .andRespond(withSuccess("{\"elements\":[]}", MediaType.APPLICATION_JSON));

        assertThat(sut.client().fetchSights(38.7167, -9.1333, 2000)).isEqualTo("{\"elements\":[]}");
        sut.server().verify();
    }

    @Test
    void ohneAusweichInstanzKommtDerFehlerDurch() {
        Sut sut = sut();
        sut.server().expect(requestTo(PRIMARY)).andRespond(withServerError());

        assertThatThrownBy(() -> sut.client().fetchFood(50.0, 8.0, 500)).isInstanceOf(RestClientResponseException.class);
        sut.server().verify();
    }

    @Test
    void leereAusweichUrlBedeutetKeine() {
        assertThat(new HttpOverpassClient(PRIMARY, "   ", "vacation-planner/test").hasFallback()).isFalse();
        assertThat(new HttpOverpassClient(PRIMARY, FALLBACK, "vacation-planner/test").hasFallback()).isTrue();
    }

    @Test
    void ohneAusweichInstanzBekommtEinAusgelasteterServerEinenZweitenVersuch() throws IOException {
        try (Server only = new Server(status(502), json("haupt"))) {
            assertThat(client(only, null).fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));
            assertThat(only.asked).hasValue(2);
        }
    }

    @Test
    void nachEinemFehlerSpringtDerAndereServerEinUndBleibtVorn() throws IOException {
        try (Server primary = new Server(status(500)); Server fallback = new Server(json("ausweich"))) {
            HttpOverpassClient client = client(primary, fallback);

            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("ausweich"));
            assertThat(client.fetchSights(50.0, 8.0, 500)).isEqualTo(body("ausweich"));

            assertThat(primary.asked).as("beim zweiten Abruf nicht mehr gefragt").hasValue(1);
            assertThat(fallback.asked).hasValue(2);
        }
    }

    @Test
    void einSchweigenderServerHaeltNichtAuf() throws IOException {
        // 25.12.2026: Die Haupt-Instanz nahm Anfragen an und antwortete nie; jede neue Liste dauerte über drei Minuten
        try (Server primary = new Server(SILENT); Server fallback = new Server(json("ausweich"))) {
            HttpOverpassClient client = client(primary, fallback);
            long start = System.nanoTime();

            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("ausweich"));
            assertThat(client.fetchShops(50.0, 8.0, 500)).isEqualTo(body("ausweich"));

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
            assertThat(primary.asked).hasValue(1);
        }
    }

    @Test
    void einAusweichServerDerNieAntwortetRuecktNichtNachVorn() throws IOException {
        // 09.12.2026: Die Haupt-Instanz war kurz ausgelastet, die Ausweich-Instanz antwortete nie
        try (Server primary = new Server(status(502), json("haupt")); Server fallback = new Server(SILENT)) {
            HttpOverpassClient client = client(primary, fallback);

            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));
            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));

            assertThat(primary.asked).hasValue(3);
            assertThat(fallback.asked).as("nur während der Auslastung gefragt").hasValue(1);
        }
    }

    @Test
    void einLangsamerServerDarfFertigRechnen() throws IOException {
        try (Server primary = new Server(new Reply(200, body("haupt"), 700)); Server fallback = new Server(status(500))) {
            assertThat(client(primary, fallback).fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));
            assertThat(primary.asked).hasValue(1);
            assertThat(fallback.asked).hasValue(1);
        }
    }

    @Test
    void faelltDerNeueErsteAusKommtDerAlteWiederNachVorn() throws IOException {
        try (Server primary = new Server(status(500), json("haupt")); Server fallback = new Server(json("ausweich"), status(500))) {
            HttpOverpassClient client = client(primary, fallback);

            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("ausweich"));
            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));
            assertThat(client.fetchFood(50.0, 8.0, 500)).isEqualTo(body("haupt"));

            assertThat(primary.asked).hasValue(3);
            assertThat(fallback.asked).hasValue(2);
        }
    }

    @Test
    void htmlFehlerseiteMitStatus200ZaehltAlsAusfall() throws IOException {
        try (Server primary = new Server(new Reply(200, "<html>runtime error: open64</html>", 0)); Server fallback = new Server(json("ausweich"))) {
            assertThat(client(primary, fallback).fetchFood(38.7167, -9.1333, 1000)).isEqualTo(body("ausweich"));
        }
    }

    @Test
    void abgebrocheneAbfrageMitLeererListeZaehltAlsAusfall() throws IOException {
        Reply aborted = new Reply(200, """
                {"elements": [], "remark": "runtime error: Query timed out in \\"query\\" at line 1 after 60 seconds."}""", 0);
        try (Server primary = new Server(aborted); Server fallback = new Server(json("ausweich"))) {
            assertThat(client(primary, fallback).fetchSights(50.0, 8.0, 5000)).isEqualTo(body("ausweich"));
        }
        try (Server only = new Server(aborted)) {
            HttpOverpassClient client = client(only, null);
            assertThatThrownBy(() -> client.fetchSights(50.0, 8.0, 5000)).hasMessageContaining("abgebrochen");
        }
    }

    @Test
    void erstWennBeideServerScheiternScheitertDerAbruf() throws IOException {
        try (Server primary = new Server(status(504)); Server fallback = new Server(status(500))) {
            HttpOverpassClient client = client(primary, fallback);

            assertThatThrownBy(() -> client.fetchFood(50.0, 8.0, 500)).isInstanceOf(RestClientResponseException.class);

            assertThat(primary.asked).as("ausgelastet: ein zweiter Versuch").hasValue(2);
            assertThat(fallback.asked).hasValue(1);
        }
    }

    // ---------------------------------------------------------------- kleine echte Server: Hier zählen Zeit und Reihenfolge

    private static HttpOverpassClient client(Server primary, Server fallback) {
        HttpOverpassClient client = new HttpOverpassClient(primary.uri(), fallback == null ? null : fallback.uri(),
                "vacation-planner/test", RestClient.builder());
        client.headStart = Duration.ofMillis(200);
        client.backoff = Duration.ofMillis(150);
        return client;
    }

    private record Reply(int status, String body, int delayMs) {
    }

    private static final Reply SILENT = new Reply(0, "", -1);

    private static Reply status(int code) {
        return new Reply(code, "", 0);
    }

    private static Reply json(String from) {
        return new Reply(200, body(from), 0);
    }

    private static String body(String from) {
        return "{\"elements\":[\"" + from + "\"]}";
    }

    /** Zählt die Anfragen und antwortet der Reihe nach; die letzte Antwort gilt für alle weiteren. */
    private static final class Server implements AutoCloseable {
        private final HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        private final CountDownLatch closed = new CountDownLatch(1);
        final AtomicInteger asked = new AtomicInteger();

        Server(Reply... plan) throws IOException {
            http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            http.createContext("/", exchange -> {
                Reply reply = plan[Math.min(asked.getAndIncrement(), plan.length - 1)];
                exchange.getRequestBody().readAllBytes();
                try {
                    if (closed.await(reply.delayMs() < 0 ? 60_000 : reply.delayMs(), TimeUnit.MILLISECONDS)) {
                        return;
                    }
                } catch (InterruptedException e) {
                    return;
                }
                byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            http.start();
        }

        URI uri() {
            return URI.create("http://" + http.getAddress().getAddress().getHostAddress() + ":" + http.getAddress().getPort() + "/api/interpreter");
        }

        @Override
        public void close() {
            closed.countDown();
            http.stop(0);
        }
    }
}
