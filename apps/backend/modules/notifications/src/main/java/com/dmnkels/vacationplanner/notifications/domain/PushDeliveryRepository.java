package com.dmnkels.vacationplanner.notifications.domain;

import java.util.UUID;

/** Zustellversuche je Eintrag und Endpunkt (#28) – macht einen wiederholten Versand bei Event-Wiederholung unschädlich. */
public interface PushDeliveryRepository {

    boolean exists(UUID notificationId, String endpoint);

    void save(PushDelivery delivery);

    /** Ausgang eines Versuchs; {@code responseCode} ist der HTTP-Status des Push-Dienstes oder {@code null}. */
    record PushDelivery(UUID notificationId, String endpoint, String status, Integer responseCode, String detail) {
    }

    String STATUS_SENT = "SENT";
    String STATUS_FAILED = "FAILED";
    String STATUS_GONE = "GONE";
}
