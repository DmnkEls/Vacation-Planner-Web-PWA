package com.dmnkels.vacationplanner.integrations.wiki;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wikidata (welche Artikel gibt es zu einem Ort?) und Wikipedia (Zusammenfassung eines Artikels). Beide frei
 * nutzbar ohne Schlüssel; Wikimedia verlangt einen User-Agent mit Kontakt als vollständige Adresse (sonst nur zehn
 * Anfragen je Minute), wenige Anfragen gleichzeitig und eine Pause nach „zu viele Anfragen“ (429). Nur das Backend
 * fragt (ADR-0015).
 */
@Component
public class WikiClient {

    private final String wikidataApi;
    private final String wikipediaPattern;
    private final String wikivoyagePattern;
    /** Pause nach 429, wenn Wikimedia keine nennt, und die längste, an die wir uns ohne neuen Versuch halten. */
    static final Duration MIN_PAUSE = Duration.ofSeconds(5);
    static final Duration MAX_PAUSE = Duration.ofMinutes(10);
    /** Überlastung meldet die Action-API trotz HTTP 200: „{"error":{"code":"cirrussearch-too-busy-error",…“. */
    private static final Pattern BUSY = Pattern.compile("^\\s*\\{\\s*\"error\"\\s*:\\s*\\{\\s*\"code\"\\s*:\\s*\"([^\"]*(?:busy|ratelimited|maxlag|readonly|internal|timeout|backend)[^\"]*)\"");
    private static final int ATTEMPTS = 3;
    private static final Duration BUSY_PAUSE = Duration.ofMillis(700);

    private final String userAgent;
    private final RestClient client;
    private final Semaphore parallel = new Semaphore(2, true);
    private volatile Instant pausedUntil = Instant.MIN;

    @Autowired
    public WikiClient(
            @Value("${app.integrations.wikidata.url:https://www.wikidata.org/w/api.php}") String wikidataApi,
            @Value("${app.integrations.wikipedia.url:https://%s.wikipedia.org/api/rest_v1/page/summary/}") String wikipediaPattern,
            @Value("${app.integrations.wikivoyage.url:https://%s.wikivoyage.org/w/api.php}") String wikivoyagePattern,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(wikidataApi, wikipediaPattern, wikivoyagePattern, userAgent, RestClient.builder().requestFactory(factory()));
    }

    WikiClient(String wikidataApi, String wikipediaPattern, String userAgent, RestClient.Builder builder) {
        this(wikidataApi, wikipediaPattern, "https://%s.wikivoyage.test/api", userAgent, builder);
    }

    WikiClient(String wikidataApi, String wikipediaPattern, String wikivoyagePattern, String userAgent, RestClient.Builder builder) {
        this.wikidataApi = wikidataApi;
        this.wikipediaPattern = wikipediaPattern;
        this.wikivoyagePattern = wikivoyagePattern;
        this.userAgent = userAgent;
        this.client = builder.build();
    }

    /** Rohes JSON von {@code wbgetentities} mit allen Sitelinks des Objekts. */
    public String entity(String wikidataId) {
        URI uri = UriComponentsBuilder.fromUriString(wikidataApi)
                .queryParam("action", "wbgetentities")
                .queryParam("ids", wikidataId)
                .queryParam("props", "sitelinks")
                .queryParam("format", "json")
                .build().toUri();
        return get(uri);
    }

    /** Wie {@link #entity(String)}, aber für bis zu 50 Kennungen auf einmal (Wikidata-Grenze je Anfrage). */
    public String entities(java.util.List<String> wikidataIds) {
        URI uri = UriComponentsBuilder.fromUriString(wikidataApi)
                .queryParam("action", "wbgetentities")
                .queryParam("ids", String.join("|", wikidataIds))
                .queryParam("props", "sitelinks")
                .queryParam("format", "json")
                .encode(StandardCharsets.UTF_8)
                .build().toUri();
        return get(uri);
    }

    /** Rohes JSON der Artikel-Zusammenfassung; {@code null}, wenn es den Artikel nicht (mehr) gibt. */
    public String summary(String language, String title) {
        String path = UriComponentsBuilder.newInstance().pathSegment(title.replace(' ', '_')).build()
                .encode(StandardCharsets.UTF_8).toUriString().substring(1);
        try {
            return get(URI.create(String.format(wikipediaPattern, language) + path));
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    /**
     * Rohes JSON des ganzen Wikivoyage-Artikels als Klartext mit „== Abschnitt ==“-Zeilen (TextExtracts,
     * {@code explaintext}, {@code exsectionformat=wiki}) – für das Reise-Briefing (#118).
     */
    public String wikivoyageText(String language, String title) {
        URI uri = UriComponentsBuilder.fromUriString(String.format(wikivoyagePattern, language))
                .queryParam("action", "query")
                .queryParam("prop", "extracts")
                .queryParam("explaintext", "1")
                .queryParam("exsectionformat", "wiki")
                .queryParam("redirects", "1")
                .queryParam("format", "json")
                .queryParam("titles", title)
                .encode(StandardCharsets.UTF_8)
                .build().toUri();
        return get(uri);
    }

    /**
     * Rohes JSON von {@code wbsearchentities}: Objekte, die in dieser Sprache genau oder ungefähr so heißen, mit ihrer
     * deutschen (sonst englischen) Bezeichnung – für Ortsnamen in fremder Schrift.
     */
    public String search(String language, String name) {
        URI uri = UriComponentsBuilder.fromUriString(wikidataApi)
                .queryParam("action", "wbsearchentities")
                .queryParam("type", "item")
                .queryParam("limit", "5")
                .queryParam("language", language)
                .queryParam("uselang", "de")
                .queryParam("format", "json")
                .queryParam("search", "{name}")
                .encode(StandardCharsets.UTF_8)
                .buildAndExpand(name).toUri();
        return get(uri);
    }

    /** Eine überlastete Suche antwortet meist beim zweiten Versuch; „nicht gefunden“ darf daraus nie werden. */
    private String get(URI uri) {
        for (int attempt = 1; ; attempt++) {
            String body = fetch(uri);
            Matcher busy = BUSY.matcher(body == null ? "" : body);
            if (!busy.find()) {
                return body;
            }
            if (attempt == ATTEMPTS) {
                WikiUnavailableException overloaded = new WikiUnavailableException("Wikimedia ist überlastet: " + busy.group(1), null);
                com.dmnkels.vacationplanner.integrations.Outages.failed("Wikimedia", overloaded);
                throw overloaded;
            }
            try {
                Thread.sleep(BUSY_PAUSE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new WikiUnavailableException("Abruf bei Wikimedia abgebrochen.", e);
            }
        }
    }

    private String fetch(URI uri) {
        if (pausedUntil.isAfter(Instant.now())) {
            throw new WikiUnavailableException("Wikimedia nimmt gerade keine weiteren Anfragen an.", null);
        }
        parallel.acquireUninterruptibly();
        try {
            String body = client.get().uri(uri).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(String.class);
            com.dmnkels.vacationplanner.integrations.Outages.ok("Wikimedia");
            return body;
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            throw e; // kein Ausfall: Artikel gibt es nicht
        } catch (HttpClientErrorException.TooManyRequests e) {
            pausedUntil = Instant.now().plus(pause(e.getResponseHeaders()));
            com.dmnkels.vacationplanner.integrations.Outages.failed("Wikimedia", e);
            throw e;
        } catch (RuntimeException e) {
            com.dmnkels.vacationplanner.integrations.Outages.failed("Wikimedia", e);
            throw e;
        } finally {
            parallel.release();
        }
    }

    /** Wartezeit aus {@code Retry-After} in Sekunden; ein Datum oder nichts zählt als {@link #MIN_PAUSE}. */
    static Duration pause(HttpHeaders headers) {
        String after = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (after == null || !after.trim().matches("\\d{1,6}")) {
            return MIN_PAUSE;
        }
        Duration wanted = Duration.ofSeconds(Long.parseLong(after.trim()));
        return wanted.compareTo(MIN_PAUSE) < 0 ? MIN_PAUSE : wanted.compareTo(MAX_PAUSE) > 0 ? MAX_PAUSE : wanted;
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(8));
        return factory;
    }
}
