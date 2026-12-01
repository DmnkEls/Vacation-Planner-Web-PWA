package com.dmnkels.vacationplanner.notifications.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Die Anmeldung eines Geräts für Web Push (#28): der Endpunkt des Push-Dienstes und die beiden Schlüssel, mit denen
 * das Backend die Nachricht für genau dieses Gerät verschlüsselt (RFC 8291). Gehört zu genau einem Nutzer.
 */
public record PushSubscription(UUID userId, String endpoint, String p256dh, String auth, String userAgent,
                               Instant createdAt, Instant lastSuccessAt) {

    /** Maximale Länge des Endpunkts (Spalte {@code endpoint VARCHAR(2048)}). */
    public static final int MAX_ENDPOINT_LENGTH = 2048;

    public PushSubscription {
        if (userId == null) {
            throw new IllegalArgumentException("Nutzer fehlt.");
        }
        if (endpoint == null || endpoint.isBlank() || endpoint.length() > MAX_ENDPOINT_LENGTH) {
            throw new IllegalArgumentException("Endpunkt fehlt oder ist zu lang.");
        }
        if (p256dh == null || p256dh.isBlank()) {
            throw new IllegalArgumentException("p256dh fehlt.");
        }
        if (auth == null || auth.isBlank()) {
            throw new IllegalArgumentException("auth fehlt.");
        }
    }
}
