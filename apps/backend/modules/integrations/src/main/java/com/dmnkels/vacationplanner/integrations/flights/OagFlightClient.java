package com.dmnkels.vacationplanner.integrations.flights;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Flugstatus von OAG (Flight Info API, kostenloser Tarif; #159). Nur das Backend fragt OAG an (ADR-0015). Der Schlüssel
 * kommt aus der Umgebung ({@code APP_FLIGHTS_OAG_KEY}), steht nur im Header {@code Subscription-Key} und nie in Logs oder
 * Fehlermeldungen. Ohne Schlüssel ist die Quelle nicht verfügbar.
 */
@Component
public class OagFlightClient implements FlightStatusSource {

    private final String key;
    private final URI url;
    private final String userAgent;
    private final RestClient client;
    private final ObjectMapper json;

    @Autowired
    public OagFlightClient(@Value("${app.flights.oag.key:}") String key,
                           @Value("${app.flights.oag.url:https://api.oag.com/flight-instances/}") String url,
                           @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent,
                           ObjectMapper json) {
        this(key, URI.create(url), userAgent, RestClient.builder().requestFactory(factory()), json);
    }

    OagFlightClient(String key, URI url, String userAgent, RestClient.Builder builder, ObjectMapper json) {
        this.key = key == null ? "" : key.trim();
        this.url = url;
        this.userAgent = userAgent;
        this.client = builder.build();
        this.json = json;
    }

    @Override
    public boolean available() {
        return !key.isEmpty();
    }

    @Override
    public Optional<FlightStatus> lookup(FlightNumbers.Parsed flight, LocalDate departureDay, String fromCode, String toCode) {
        if (!available()) {
            throw new FlightLookupException("Kein OAG-Schlüssel eingerichtet.", false, null);
        }
        URI uri = UriComponentsBuilder.fromUri(url)
                .queryParam("CarrierCode", flight.carrier())
                .queryParam("FlightNumber", flight.number())
                .queryParam("DepartureDateTime", departureDay + "/" + departureDay)
                .queryParam("CodeType", "IATA")
                .queryParam("Content", "Status")
                .queryParam("Limit", 10)
                .queryParam("version", "v2")
                .build().toUri();
        String body;
        try {
            body = client.get().uri(uri)
                    .header("Subscription-Key", key)
                    .header(HttpHeaders.USER_AGENT, userAgent)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            // Nur der Statuscode: Antworttexte und Adressen bleiben aus der Meldung.
            throw new FlightLookupException("OAG antwortet mit HTTP " + e.getStatusCode().value(),
                    e.getStatusCode().value() == 429, null);
        } catch (RuntimeException e) {
            throw new FlightLookupException("OAG nicht erreichbar: " + e.getClass().getSimpleName(), false, null);
        }
        if (body == null || !body.stripLeading().startsWith("{")) {
            throw new FlightLookupException("OAG lieferte keine JSON-Antwort.", false, null);
        }
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (RuntimeException e) {
            throw new FlightLookupException("OAG-Antwort nicht lesbar.", false, null);
        }
        return OagResponseParser.parse(root, fromCode, toCode, departureDay);
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }
}
