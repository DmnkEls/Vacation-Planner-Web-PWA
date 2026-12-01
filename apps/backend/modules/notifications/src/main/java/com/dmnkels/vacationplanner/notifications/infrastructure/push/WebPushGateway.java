package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import com.dmnkels.vacationplanner.notifications.domain.PushGateway;
import com.dmnkels.vacationplanner.notifications.domain.PushKeys;
import com.dmnkels.vacationplanner.notifications.domain.PushKeyRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;

/**
 * Einziger Weg zum Push-Dienst des Browsers (RFC 8030): verschlüsselt (RFC 8291), signiert (RFC 8292), mit Zeitlimit
 * und ohne Wiederholung – ein fehlgeschlagener Versuch wird festgehalten, die Erinnerung erscheint dann trotzdem
 * im Benachrichtigungskanal der Reise. Endpunkte müssen {@code https} sein und dürfen nicht auf ein lokales Ziel
 * zeigen, damit niemand das Backend als Strohmann für Aufrufe ins interne Netz nutzen kann.
 */
@Component
public class WebPushGateway implements PushGateway {

    private static final Logger log = LoggerFactory.getLogger(WebPushGateway.class);

    private final PushKeyRepository keys;
    private final String subject;
    private final boolean allowInsecure;
    private final RestClient client;

    @Autowired
    public WebPushGateway(PushKeyRepository keys,
                          @Value("${app.notifications.push.subject:https://github.com/DmnkEls/vacation-planner}") String subject,
                          @Value("${app.notifications.push.allow-insecure-endpoints:false}") boolean allowInsecure) {
        this(keys, subject, allowInsecure, factory());
    }

    WebPushGateway(PushKeyRepository keys, String subject, boolean allowInsecure, SimpleClientHttpRequestFactory factory) {
        this.keys = keys;
        this.subject = subject;
        this.allowInsecure = allowInsecure;
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public Result send(PushSubscription subscription, String payload, int ttlSeconds) {
        URI endpoint;
        try {
            endpoint = URI.create(subscription.endpoint());
        } catch (IllegalArgumentException e) {
            return new Result(Status.FAILED, 0, "Endpunkt keine URL");
        }
        String problem = check(endpoint);
        if (problem != null) {
            log.warn("[PUSH] Endpunkt abgelehnt: {}", problem);
            return new Result(Status.FAILED, 0, problem);
        }
        byte[] uaPublic;
        byte[] uaAuth;
        try {
            uaPublic = EcKeys.fromBase64Url(subscription.p256dh());
            uaAuth = EcKeys.fromBase64Url(subscription.auth());
        } catch (IllegalArgumentException e) {
            return new Result(Status.FAILED, 0, "Schlüssel des Geräts nicht lesbar");
        }
        PushKeys applicationKeys = keys.getOrCreate();
        KeyPair senderKeys = EcKeys.generate();
        byte[] body = WebPushEncryptor.encrypt(payload.getBytes(StandardCharsets.UTF_8), uaPublic, uaAuth, senderKeys);
        String authorization = VapidSigner.authorization(endpoint, applicationKeys, subject, Instant.now());
        int status;
        try {
            status = client.post()
                    .uri(endpoint)
                    .header(HttpHeaders.CONTENT_TYPE, "application/octet-stream")
                    .header(HttpHeaders.CONTENT_ENCODING, "aes128gcm")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .header("TTL", String.valueOf(ttlSeconds))
                    .header("Urgency", "normal")
                    .body(body)
                    .exchange((request, response) -> response.getStatusCode().value());
        } catch (Exception e) {
            log.warn("[PUSH] Zustellung an {} fehlgeschlagen: {}", host(endpoint), e.toString());
            return new Result(Status.FAILED, 0, shorten(e.toString()));
        }
        if (status >= 200 && status < 300) {
            return new Result(Status.SENT, status, null);
        }
        if (status == 404 || status == 410) {
            log.info("[PUSH] Gerät nicht mehr angemeldet ({} {})", status, host(endpoint));
            return new Result(Status.GONE, status, "Gerät nicht mehr angemeldet");
        }
        log.warn("[PUSH] Push-Dienst antwortete {} für {}", status, host(endpoint));
        return new Result(Status.FAILED, status, "Push-Dienst antwortete " + status);
    }

    /** Nur Tests ({@code allow-insecure-endpoints=true}) dürfen {@code http} und lokale Ziele verwenden. */
    private String check(URI endpoint) {
        if (allowInsecure) {
            return null;
        }
        if (!"https".equalsIgnoreCase(endpoint.getScheme())) {
            return "Endpunkt muss https sein";
        }
        String host = endpoint.getHost();
        if (host == null || host.isBlank()) {
            return "Endpunkt ohne Host";
        }
        String lower = host.toLowerCase();
        boolean literal = lower.matches("[0-9.]+") || lower.contains(":");
        if (literal || lower.equals("localhost") || lower.endsWith(".localhost") || lower.endsWith(".local")
                || lower.endsWith(".internal")) {
            return "Endpunkt zeigt auf ein lokales Ziel";
        }
        return null;
    }

    private static String host(URI endpoint) {
        return String.valueOf(endpoint.getHost());
    }

    private static String shorten(String text) {
        return text.length() <= 400 ? text : text.substring(0, 400);
    }

    private static SimpleClientHttpRequestFactory factory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return factory;
    }
}
