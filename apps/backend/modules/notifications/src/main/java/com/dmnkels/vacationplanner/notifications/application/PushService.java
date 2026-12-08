package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import com.dmnkels.vacationplanner.notifications.domain.PushDeliveryRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushGateway;
import com.dmnkels.vacationplanner.notifications.domain.PushKeyRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushSettingsRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscription;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Web Push (#28): Geräte anmelden und abmelden, Push je Reise an- und abschalten, Testnachricht, und die Zustellung
 * eines Eintrags an alle angemeldeten Geräte der Teilnehmer. Zustellung heißt höchstens einmal je Eintrag und Gerät –
 * ein Gerät, das der Push-Dienst nicht mehr kennt (404/410), wird abgemeldet.
 */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);
    private static final JsonMapper JSON = JsonMapper.builder().findAndAddModules().build();
    static final int REMINDER_TTL_SECONDS = 24 * 60 * 60;
    static final int TEST_TTL_SECONDS = 60;

    /** Öffentlicher Anwendungsschlüssel (base64url), den der Browser für die Anmeldung braucht. */
    public record PushKeyView(String publicKey) {
    }

    /** Was der Browser bei der Anmeldung liefert. */
    public record RegisterRequest(String endpoint, Keys keys, String userAgent) {
        public record Keys(String p256dh, String auth) {
        }
    }

    /** Ein angemeldetes Gerät, wie es der Nutzer sieht; der Endpunkt ist sein Schlüssel. */
    public record SubscriptionView(String endpoint, String userAgent, Instant createdAt, Instant lastSuccessAt) {
    }

    /** Anzahl der Testnachrichten, die der Push-Dienst angenommen bzw. abgelehnt hat. */
    public record TestResult(int sent, int failed) {
    }

    public record SettingsView(boolean enabled) {
    }

    private final PushSubscriptionRepository subscriptions;
    private final PushSettingsRepository settings;
    private final PushDeliveryRepository deliveries;
    private final PushKeyRepository keys;
    private final PushGateway gateway;
    private final TripAccess access;
    private final int ttlSeconds;

    @Autowired
    public PushService(PushSubscriptionRepository subscriptions, PushSettingsRepository settings,
                       PushDeliveryRepository deliveries, PushKeyRepository keys, PushGateway gateway,
                       TripAccess access,
                       @Value("${app.notifications.push.ttl-seconds:86400}") int ttlSeconds) {
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.deliveries = deliveries;
        this.keys = keys;
        this.gateway = gateway;
        this.access = access;
        this.ttlSeconds = ttlSeconds;
    }

    public PushKeyView key() {
        return new PushKeyView(keys.getOrCreate().publicKey());
    }

    public SubscriptionView register(UUID userId, RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Anmeldung fehlt.");
        }
        String endpoint = requireEndpoint(request.endpoint());
        String p256dh = requireKey(request.keys() == null ? null : request.keys().p256dh(), 65, "p256dh");
        String auth = requireKey(request.keys() == null ? null : request.keys().auth(), 16, "auth");
        String userAgent = request.userAgent() == null ? null : shorten(request.userAgent(), 255);
        PushSubscription subscription = new PushSubscription(userId, endpoint, p256dh, auth, userAgent, Instant.now(), null);
        try {
            subscriptions.save(subscription);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Anmeldung konnte nicht gespeichert werden: " + e.getMessage());
        }
        log.info("[PUSH] Gerät angemeldet (user={}, host={})", userId, host(endpoint));
        return view(subscriptions.findByEndpoint(endpoint).orElseThrow());
    }

    /** Abmelden ist idempotent; fremde Endpunkte werden nicht entfernt, ohne dass das auffällt. */
    public void remove(UUID userId, String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("Endpunkt fehlt.");
        }
        subscriptions.findByEndpoint(endpoint).filter(s -> s.userId().equals(userId)).ifPresent(s -> {
            subscriptions.deleteByEndpoint(endpoint);
            log.info("[PUSH] Gerät abgemeldet (user={}, host={})", userId, host(endpoint));
        });
    }

    public List<SubscriptionView> list(UUID userId) {
        return subscriptions.findByUserId(userId).stream().map(PushService::view).toList();
    }

    public SettingsView settings(UUID tripId, UUID userId) {
        access.requireView(tripId, userId);
        return new SettingsView(settings.isEnabled(tripId, userId));
    }

    public SettingsView setSettings(UUID tripId, UUID userId, boolean enabled) {
        access.requireView(tripId, userId);
        settings.set(tripId, userId, enabled);
        return new SettingsView(enabled);
    }

    /**
     * Nachricht an alle Geräte genau eines Nutzers, ohne Eintrag im Kanal einer Reise – etwa „Buchung eingetragen“
     * (#114), die nur den betrifft, der sie geteilt hat.
     */
    public void sendToUser(UUID userId, String title, String body, String url, String tag) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("body", body);
        payload.put("url", url == null || !url.startsWith("/") ? "/" : url);
        payload.put("tag", tag);
        String message = JSON.writeValueAsString(payload);
        for (PushSubscription subscription : subscriptions.findByUserId(userId)) {
            try {
                PushGateway.Result result = gateway.send(subscription, message, ttlSeconds);
                if (result.status() == PushGateway.Status.SENT) {
                    subscriptions.touchSuccess(subscription.endpoint(), Instant.now());
                } else {
                    retireIfGone(subscription, result);
                }
            } catch (RuntimeException e) {
                log.warn("[PUSH] Nachricht an ein Gerät fehlgeschlagen (user={}, host={}): {}",
                        userId, host(subscription.endpoint()), e.toString());
            }
        }
    }

    /** Schickt eine Testnachricht an alle Geräte des Nutzers – ohne Reise, der Klick öffnet die Startseite. */
    public TestResult sendTest(UUID userId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "Test-Benachrichtigung");
        payload.put("body", "Push funktioniert: Erinnerungen dieser Reisen kommen auf diesem Gerät an.");
        payload.put("url", "/");
        payload.put("tag", "push-test");
        int sent = 0;
        int failed = 0;
        for (PushSubscription subscription : subscriptions.findByUserId(userId)) {
            try {
                PushGateway.Result result = gateway.send(subscription, JSON.writeValueAsString(payload), TEST_TTL_SECONDS);
                if (result.status() == PushGateway.Status.SENT) {
                    sent++;
                    subscriptions.touchSuccess(subscription.endpoint(), Instant.now());
                } else {
                    failed++;
                    retireIfGone(subscription, result);
                }
            } catch (RuntimeException e) {
                failed++; // ein Gerät hält die anderen nicht auf
                log.warn("[PUSH] Testnachricht an ein Gerät fehlgeschlagen (user={}, host={}): {}",
                        userId, host(subscription.endpoint()), e.toString());
            }
        }
        return new TestResult(sent, failed);
    }

    /**
     * Zustellung eines Eintrags an alle Geräte der Teilnehmer, die Push für die Reise nicht abgeschaltet haben.
     * Fehler eines Geräts betreffen die anderen nicht; der Eintrag bleibt ohnehin im Kanal der Reise.
     */
    public void deliver(Notification notification) {
        List<UUID> recipients;
        try {
            recipients = access.participantIdsOf(notification.tripId());
        } catch (RuntimeException e) {
            log.warn("[PUSH] Teilnehmer der Reise {} nicht lesbar: {}", notification.tripId(), e.toString());
            return;
        }
        String payload = JSON.writeValueAsString(payloadFor(notification));
        for (UUID user : recipients) {
            if (!settings.isEnabled(notification.tripId(), user)) {
                continue;
            }
            for (PushSubscription subscription : subscriptions.findByUserId(user)) {
                try {
                    deliverToDevice(notification, subscription, payload, ttlSeconds);
                } catch (RuntimeException e) {
                    // etwa wenn ein parallel laufender Eintrag dasselbe verschwundene Gerät gerade abgemeldet hat
                    log.warn("[PUSH] Zustellung an ein Gerät fehlgeschlagen (user={}, host={}): {}",
                            user, host(subscription.endpoint()), e.toString());
                }
            }
        }
    }

    private void deliverToDevice(Notification notification, PushSubscription subscription, String payload, int ttl) {
        if (deliveries.exists(notification.id(), subscription.endpoint())) {
            return; // genau einmal je Eintrag und Gerät
        }
        PushGateway.Result result = gateway.send(subscription, payload, ttl);
        deliveries.save(new PushDeliveryRepository.PushDelivery(notification.id(), subscription.endpoint(),
                status(result), result.responseCode() == 0 ? null : result.responseCode(), result.detail()));
        if (result.status() == PushGateway.Status.SENT) {
            subscriptions.touchSuccess(subscription.endpoint(), Instant.now());
        } else {
            retireIfGone(subscription, result);
        }
    }

    /** Der Service Worker öffnet bei einem Klick die Fristenliste (Fristen), die Strecken (Flüge) oder die Reise selbst. */
    static Map<String, Object> payloadFor(Notification notification) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", notification.title());
        payload.put("body", notification.body());
        boolean deadline = "DEADLINE_REMINDER".equals(notification.type());
        boolean flight = FlightStatusHandler.TYPE.equals(notification.type());
        payload.put("url", "/trips/" + notification.tripId() + (deadline ? "/deadlines" : flight ? "/routes" : ""));
        // Flugmeldungen ersetzen sich je Reise gegenseitig, damit eine wachsende Verspätung nur die neueste zeigt.
        payload.put("tag", (flight ? "flight-" : "trip-") + notification.tripId());
        return payload;
    }

    private void retireIfGone(PushSubscription subscription, PushGateway.Result result) {
        if (result.status() == PushGateway.Status.GONE) {
            subscriptions.deleteByEndpoint(subscription.endpoint());
            log.info("[PUSH] Gerät nicht mehr angemeldet – Anmeldung entfernt (host={})", host(subscription.endpoint()));
        }
    }

    private static String status(PushGateway.Result result) {
        return switch (result.status()) {
            case SENT -> PushDeliveryRepository.STATUS_SENT;
            case GONE -> PushDeliveryRepository.STATUS_GONE;
            case FAILED -> PushDeliveryRepository.STATUS_FAILED;
        };
    }

    private static String requireEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("Endpunkt fehlt.");
        }
        if (endpoint.length() > PushSubscription.MAX_ENDPOINT_LENGTH) {
            throw new IllegalArgumentException("Endpunkt ist zu lang.");
        }
        URI uri;
        try {
            uri = URI.create(endpoint.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Endpunkt ist keine URL.");
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            throw new IllegalArgumentException("Endpunkt ist keine absolute URL.");
        }
        return uri.toString();
    }

    /** base64url ohne Padding, nach dem Dekodieren genau {@code length} Byte. */
    private static String requireKey(String value, int length, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " fehlt.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(name + " ist kein base64url-Schlüssel (" + length + " Byte erwartet).");
        }
        if (decoded.length != length) {
            throw new IllegalArgumentException(name + " hat die falsche Länge (" + length + " Byte erwartet).");
        }
        return value;
    }

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String host(String endpoint) {
        try {
            return String.valueOf(URI.create(endpoint).getHost());
        } catch (IllegalArgumentException e) {
            return "?";
        }
    }

    private static SubscriptionView view(PushSubscription s) {
        return new SubscriptionView(s.endpoint(), s.userAgent(), s.createdAt(), s.lastSuccessAt());
    }
}
