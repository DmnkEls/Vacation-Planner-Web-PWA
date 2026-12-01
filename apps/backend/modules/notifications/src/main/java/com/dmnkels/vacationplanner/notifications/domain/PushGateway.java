package com.dmnkels.vacationplanner.notifications.domain;

/** Der Weg zum Push-Dienst des Browsers (RFC 8291/8292): verschlüsseln, signieren, senden. Implementiert die Infrastruktur. */
public interface PushGateway {

    /** Ausgang eines Versuchs. {@code GONE} (404/410) heißt: das Gerät ist nicht mehr angemeldet. */
    enum Status { SENT, FAILED, GONE }

    /**
     * @param payload     JSON (UTF-8), höchstens wenige Kilobyte
     * @param ttlSeconds  wie lange der Push-Dienst die Nachricht vorhält, wenn das Gerät offline ist
     */
    Result send(PushSubscription subscription, String payload, int ttlSeconds);

    record Result(Status status, int responseCode, String detail) {
    }
}
