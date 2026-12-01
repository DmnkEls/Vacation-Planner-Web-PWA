package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Ein Zustellversuch je Eintrag und Endpunkt (Tabelle {@code push_deliveries}, #28) – macht den Versand genau einmal. */
@Entity
@Table(name = "push_deliveries", schema = "notifications")
@IdClass(PushDeliveryEntity.Key.class)
public class PushDeliveryEntity {

    @Id
    private UUID notificationId;

    @Id
    @Column(length = 2048)
    private String endpoint;

    @Column(length = 16)
    private String status;

    private Integer responseCode;

    @Column(length = 500)
    private String detail;

    private Instant sentAt;

    public PushDeliveryEntity() {
    }

    public PushDeliveryEntity(UUID notificationId, String endpoint, String status, Integer responseCode, String detail,
                              Instant sentAt) {
        this.notificationId = notificationId;
        this.endpoint = endpoint;
        this.status = status;
        this.responseCode = responseCode;
        this.detail = detail;
        this.sentAt = sentAt;
    }

    public static class Key implements Serializable {
        private UUID notificationId;
        private String endpoint;

        public Key() {
        }

        public Key(UUID notificationId, String endpoint) {
            this.notificationId = notificationId;
            this.endpoint = endpoint;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Key key)) {
                return false;
            }
            return Objects.equals(notificationId, key.notificationId) && Objects.equals(endpoint, key.endpoint);
        }

        @Override
        public int hashCode() {
            return Objects.hash(notificationId, endpoint);
        }
    }
}
