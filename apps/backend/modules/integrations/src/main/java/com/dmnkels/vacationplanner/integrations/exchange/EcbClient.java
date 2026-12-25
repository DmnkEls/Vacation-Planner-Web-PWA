package com.dmnkels.vacationplanner.integrations.exchange;

import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;

/**
 * Holt die Referenzkurse der Europäischen Zentralbank (frei nutzbar, ohne Schlüssel, einmal je Werktag
 * gegen 16 Uhr aktualisiert). Nur das Backend ruft die EZB auf (ADR-0015), mit Zeitlimit und Wiederholung.
 */
@Component
public class EcbClient {

    private final URI url;
    private final String userAgent;
    private final RestClient client;
    private final Retry retry = Retry.of("ecb", RetryConfig.custom()
            .maxAttempts(2)
            .waitDuration(Duration.ofSeconds(1))
            .retryExceptions(Exception.class)
            .build());

    @Autowired
    public EcbClient(
            @Value("${app.integrations.ecb.url:https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml}") String url,
            @Value("${app.integrations.user-agent:vacation-planner/0.1 (https://github.com/DmnkEls/vacation-planner)}") String userAgent) {
        this(URI.create(url), userAgent, RestClient.builder().requestFactory(factory()));
    }

    EcbClient(URI url, String userAgent, RestClient.Builder builder) {
        this.url = url;
        this.userAgent = userAgent;
        this.client = builder.build();
    }

    /** Aktuelle Tageskurse; wirft, wenn die EZB nicht erreichbar ist oder Unlesbares liefert. */
    public EcbRates latest() {
        return Retry.decorateSupplier(retry, () -> EcbRatesParser.parse(client.get()
                .uri(url)
                .header(HttpHeaders.USER_AGENT, userAgent)
                .retrieve()
                .body(String.class))).get();
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(8));
        return factory;
    }
}
