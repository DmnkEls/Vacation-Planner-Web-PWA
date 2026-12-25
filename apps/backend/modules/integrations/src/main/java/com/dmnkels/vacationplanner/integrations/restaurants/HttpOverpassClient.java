package com.dmnkels.vacationplanner.integrations.restaurants;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Overpass-Aufruf (ADR-0015, ADR-0021): nur vom Backend, mit eigenem User-Agent, mit Zeitlimit und höchstens einem
 * Ausweich-Server. Zuerst kommt der Server, der zuletzt geantwortet hat; schweigt er, springt der andere ein. Die
 * Abfrage läuft als POST, weil sie länger als eine URL verträgt. Overpass ist für gelegentliche Abrufe gedacht – der
 * Aufrufer ({@link RestaurantService}) stellt jede Anfrage höchstens einmal pro Tag.
 */
@Component
public class HttpOverpassClient implements OverpassClient {

    private static final Logger log = LoggerFactory.getLogger(HttpOverpassClient.class);
    /** Speisebetriebe im Umkreis; {@code out center} liefert auch für Flächen (Ways, Relationen) einen Mittelpunkt. */
    static final String QUERY = "[out:json][timeout:60];nwr[\"amenity\"~\"^(restaurant|fast_food|cafe)$\"](around:%d,%.6f,%.6f);out center;";
    /** Supermärkte und kleine Läden (#219). */
    static final String SHOP_QUERY = "[out:json][timeout:60];nwr[\"shop\"~\"^(supermarket|convenience)$\"][\"name\"](around:%d,%.6f,%.6f);out center;";

    /** So meldet Overpass eine abgebrochene Abfrage; „runtime remark“ wäre nur ein Hinweis. */
    private static final Pattern ABORTED = Pattern.compile("\"remark\"\\s*:\\s*\"runtime error");

    /** So lange rechnet der bevorzugte Server allein; danach bekommt der andere dieselbe Frage. Gesund antwortet einer meist in 1–10 s. */
    static final Duration HEAD_START = Duration.ofSeconds(10);
    /** Pause vor dem zweiten Versuch bei einem ausgelasteten Server – so bittet er darum. */
    static final Duration BACKOFF = Duration.ofSeconds(5);

    private final URI primary;
    private final URI fallback;
    private final String userAgent;
    private final RestClient client;
    /** Wer zuletzt geantwortet hat, wird zuerst gefragt; nach dem Start ist das die Haupt-Instanz. */
    private volatile URI preferred;
    /** Nur für Tests änderbar. */
    Duration headStart = HEAD_START;
    Duration backoff = BACKOFF;

    @Autowired
    public HttpOverpassClient(
            @Value("${app.integrations.overpass.base-url:https://overpass-api.de/api/interpreter}") String baseUrl,
            @Value("${app.integrations.overpass.fallback-url:}") String fallbackUrl,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(URI.create(baseUrl), fallbackUrl == null || fallbackUrl.isBlank() ? null : URI.create(fallbackUrl), userAgent,
                RestClient.builder().requestFactory(factory()));
    }

    HttpOverpassClient(URI primary, URI fallback, String userAgent, RestClient.Builder builder) {
        this.primary = primary;
        this.fallback = fallback;
        this.preferred = primary;
        this.userAgent = userAgent;
        this.client = builder.build();
    }

    /** Die öffentliche Instanz braucht für einen Umkreis oft 30–60 s; deshalb großzügig, aber endlich. */
    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(90));
        return factory;
    }

    /** Nur für Tests: ist eine Ausweich-Instanz konfiguriert? */
    boolean hasFallback() {
        return fallback != null;
    }

    @Override
    public String fetchFood(double lat, double lon, int radiusM) {
        return fetch(String.format(Locale.ROOT, QUERY, radiusM, lat, lon));
    }

    @Override
    public String fetchShops(double lat, double lon, int radiusM) {
        return fetch(String.format(Locale.ROOT, SHOP_QUERY, radiusM, lat, lon));
    }

    @Override
    public String fetchSights(double lat, double lon, int radiusM) {
        return fetch(String.format(Locale.ROOT, Sights.QUERY, radiusM, lat, lon));
    }

    @Override
    public String fetchCountry(double lat, double lon) {
        return fetch(String.format(Locale.ROOT,
                "[out:json][timeout:25];is_in(%.6f,%.6f)->.a;area.a[\"admin_level\"=\"2\"][\"ISO3166-1\"];out tags;", lat, lon));
    }

    private String fetch(String query) {
        try {
            String body = ask(query);
            com.dmnkels.vacationplanner.integrations.Outages.ok("Overpass");
            return body;
        } catch (RuntimeException e) {
            com.dmnkels.vacationplanner.integrations.Outages.failed("Overpass", e);
            throw e;
        }
    }

    private record Answer(URI server, String body) {
    }

    /**
     * Fragt zuerst den Server, der zuletzt geantwortet hat. Scheitert er oder schweigt er länger als {@link #headStart},
     * bekommt der andere dieselbe Frage, und die erste Antwort zählt. Der erste rechnet dabei weiter: Er kann nur langsam
     * sein, und der andere kann ausgefallen sein (am 09.12.2026 antwortete der Ausweich-Server nie). Nach vorn rückt ein
     * Server deshalb erst, wenn er wirklich geantwortet hat.
     */
    private String ask(String query) {
        URI first = preferred;
        URI second = first.equals(primary) ? fallback : primary;
        CompletableFuture<Answer> answer = new CompletableFuture<>();
        CompletableFuture<String> trouble = new CompletableFuture<>();
        AtomicInteger hopes = new AtomicInteger(second == null ? 1 : 2);

        Thread.startVirtualThread(() -> {
            try {
                answer.complete(new Answer(first, execute(first, query)));
            } catch (Throwable e) {
                trouble.complete(String.valueOf(e.getMessage()));
                if (busy(e) && !answeredWithin(answer, backoff)) {
                    attempt(first, query, answer, hopes);
                } else {
                    giveUp(answer, hopes, e);
                }
            }
        });
        if (second != null) {
            answer.whenComplete((a, e) -> trouble.complete(null));
            String reason = trouble.completeOnTimeout("keine Antwort nach " + headStart.toSeconds() + " s", headStart.toMillis(),
                    TimeUnit.MILLISECONDS).join();
            if (!answer.isDone()) {
                log.warn("[overpass] {}: {} – frage auch {}", first.getHost(), reason, second.getHost());
                Thread.startVirtualThread(() -> attempt(second, query, answer, hopes));
            }
        }
        Answer winner = await(answer);
        if (!winner.server().equals(preferred)) {
            log.info("[overpass] {} hat geantwortet und kommt ab jetzt zuerst", winner.server().getHost());
            preferred = winner.server();
        }
        return winner.body();
    }

    private void attempt(URI server, String query, CompletableFuture<Answer> answer, AtomicInteger hopes) {
        try {
            answer.complete(new Answer(server, execute(server, query)));
        } catch (Throwable e) {
            giveUp(answer, hopes, e);
        }
    }

    /** Erst wenn kein Server mehr antworten kann, scheitert der Aufruf. */
    private static void giveUp(CompletableFuture<Answer> answer, AtomicInteger hopes, Throwable e) {
        if (hopes.decrementAndGet() == 0) {
            answer.completeExceptionally(e);
        }
    }

    private static boolean answeredWithin(CompletableFuture<Answer> answer, Duration pause) {
        try {
            answer.get(pause.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException e) {
            return false;
        } catch (ExecutionException | InterruptedException e) {
            return true;
        }
    }

    private static Answer await(CompletableFuture<Answer> answer) {
        try {
            return answer.get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Overpass-Abfrage abgebrochen", e);
        }
    }

    /** Überlastet statt kaputt: lohnt nach kurzer Pause einen zweiten Versuch. Wer schon bis zum Zeitlimit schwieg, nicht. */
    static boolean busy(Throwable e) {
        if (e instanceof org.springframework.web.client.HttpStatusCodeException status) {
            int code = status.getStatusCode().value();
            return code == 429 || code == 502 || code == 503 || code == 504;
        }
        return e instanceof org.springframework.web.client.RestClientException
                && !(e.getCause() instanceof java.net.SocketTimeoutException);
    }

    private String execute(URI endpoint, String query) {
        String body = client.post()
                .uri(endpoint)
                .header(HttpHeaders.USER_AGENT, userAgent)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("data=" + URLEncoder.encode(query, StandardCharsets.UTF_8))
                .retrieve()
                .body(String.class);
        // Manche Spiegel antworten bei eigenen Fehlern mit 200 und einer HTML-Seite (z. B. „runtime error: open64 …“).
        // Das ist ein Ausfall wie 502, damit der nächste Server drankommt.
        if (body == null || !body.stripLeading().startsWith("{")) {
            throw new org.springframework.web.client.RestClientException(
                    "Overpass " + endpoint.getHost() + " antwortet ohne JSON (vermutlich eine Fehlerseite)");
        }
        // Bricht eine Abfrage ab (Zeit, Speicher), kommt sie trotzdem mit 200 und einer leeren oder halben Liste. Ohne
        // diese Prüfung stünde einen Tag lang „nichts gefunden“ im Zwischenspeicher.
        if (ABORTED.matcher(body).find()) {
            throw new org.springframework.web.client.RestClientException("Overpass " + endpoint.getHost() + " hat die Abfrage abgebrochen");
        }
        return body;
    }
}
