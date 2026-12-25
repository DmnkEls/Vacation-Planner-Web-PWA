package com.dmnkels.vacationplanner.integrations.restaurants;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zeitzone am Ort über Open-Meteo ({@code timezone=auto}) – dieselbe Quelle wie das Wetter, keine zusätzliche
 * Abhängigkeit. „Jetzt geöffnet“ hängt an der Ortszeit, nicht an der Uhr des Servers. Das Ergebnis ändert sich nie,
 * deshalb bleibt es pro Gitterzelle im Prozess. Scheitert die Anfrage, gilt die Zone als unbekannt – die Liste
 * bleibt nutzbar, nur ohne „jetzt geöffnet“.
 */
@Component
public class OpenMeteoTimeZoneLookup implements TimeZoneLookup {

    private static final Logger log = LoggerFactory.getLogger(OpenMeteoTimeZoneLookup.class);
    private static final int MAX_ENTRIES = 2_000;

    /** Antwortmodell für den Open-Meteo forecast-Endpoint (Auszug). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Forecast(String timezone) {
    }

    private final RestClient client;
    private final String userAgent;
    /** ~1 km Raster: fein genug für Zeitzonengrenzen, grob genug, um den Speicher zu begrenzen. */
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    @Autowired
    public OpenMeteoTimeZoneLookup(
            @Value("${app.integrations.open-meteo.base-url:https://api.open-meteo.com}") String baseUrl,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.userAgent = userAgent;
    }

    OpenMeteoTimeZoneLookup(RestClient.Builder builder, String userAgent) {
        this.client = builder.build();
        this.userAgent = userAgent;
    }

    @Override
    public String zoneFor(double lat, double lon) {
        String key = String.format(Locale.ROOT, "%.2f,%.2f", lat, lon);
        String known = cache.get(key);
        if (known != null) {
            return known.isEmpty() ? null : known;
        }
        String zone = null;
        try {
            Forecast forecast = client.get()
                    .uri(uri -> uri.path("/v1/forecast")
                            .queryParam("latitude", lat)
                            .queryParam("longitude", lon)
                            .queryParam("timezone", "auto")
                            .queryParam("current", "temperature_2m")
                            .build())
                    .header(HttpHeaders.USER_AGENT, userAgent)
                    .retrieve()
                    .body(Forecast.class);
            zone = forecast == null || forecast.timezone() == null || forecast.timezone().isBlank()
                    ? null : forecast.timezone().trim();
            if (zone != null && !zone.contains("/")) {
                zone = null; // Open-Meteo meldet „GMT“ nur ohne Zuordnung – dann lieber unbekannt
            }
        } catch (RuntimeException e) {
            log.warn("[timezone] Ortszeit für {},{} nicht ermittelbar: {}", lat, lon, e.getMessage());
        }
        if (cache.size() >= MAX_ENTRIES) {
            cache.clear();
        }
        cache.put(key, zone == null ? "" : zone);
        return zone;
    }
}
