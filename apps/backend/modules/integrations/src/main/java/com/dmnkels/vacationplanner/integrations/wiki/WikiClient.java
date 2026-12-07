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

/**
 * Wikidata (welche Artikel gibt es zu einem Ort?) und Wikipedia (Zusammenfassung eines Artikels). Beide frei
 * nutzbar ohne Schlüssel; Wikimedia verlangt einen aussagekräftigen User-Agent. Nur das Backend fragt (ADR-0015).
 */
@Component
public class WikiClient {

    private final String wikidataApi;
    private final String wikipediaPattern;
    private final String wikivoyagePattern;
    private final String userAgent;
    private final RestClient client;

    @Autowired
    public WikiClient(
            @Value("${app.integrations.wikidata.url:https://www.wikidata.org/w/api.php}") String wikidataApi,
            @Value("${app.integrations.wikipedia.url:https://%s.wikipedia.org/api/rest_v1/page/summary/}") String wikipediaPattern,
            @Value("${app.integrations.wikivoyage.url:https://%s.wikivoyage.org/w/api.php}") String wikivoyagePattern,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (github.com/DmnkEls/vacation-planner)}") String userAgent) {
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

    private String get(URI uri) {
        try {
            String body = client.get().uri(uri).header(HttpHeaders.USER_AGENT, userAgent).retrieve().body(String.class);
            com.dmnkels.vacationplanner.integrations.Outages.ok("Wikimedia");
            return body;
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            throw e; // kein Ausfall: Artikel gibt es nicht
        } catch (RuntimeException e) {
            com.dmnkels.vacationplanner.integrations.Outages.failed("Wikimedia", e);
            throw e;
        }
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(8));
        return factory;
    }
}
