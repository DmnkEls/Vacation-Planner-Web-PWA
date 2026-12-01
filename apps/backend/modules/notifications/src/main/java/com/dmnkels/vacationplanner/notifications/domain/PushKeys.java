package com.dmnkels.vacationplanner.notifications.domain;

/** Anwendungsschlüssel für Web Push (VAPID, RFC 8292), base64url: {@code publicKey} 65 Byte unkompriert, {@code privateKey} 32 Byte. */
public record PushKeys(String publicKey, String privateKey) {

    public PushKeys {
        if (publicKey == null || publicKey.isBlank() || privateKey == null || privateKey.isBlank()) {
            throw new IllegalArgumentException("Web-Push-Schlüssel fehlen.");
        }
    }
}
