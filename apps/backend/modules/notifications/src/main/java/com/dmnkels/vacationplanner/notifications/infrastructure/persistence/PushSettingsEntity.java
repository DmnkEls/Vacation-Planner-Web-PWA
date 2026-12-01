package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Schalter „Push für diese Reise“ je Reise und Nutzer (Tabelle {@code push_settings}, #28). */
@Entity
@Table(name = "push_settings", schema = "notifications")
@IdClass(PushSettingsEntity.Key.class)
public class PushSettingsEntity {

    @Id
    private UUID tripId;

    @Id
    private UUID userId;

    private boolean enabled;

    public PushSettingsEntity() {
    }

    public PushSettingsEntity(UUID tripId, UUID userId, boolean enabled) {
        this.tripId = tripId;
        this.userId = userId;
        this.enabled = enabled;
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public static class Key implements Serializable {
        private UUID tripId;
        private UUID userId;

        public Key() {
        }

        public Key(UUID tripId, UUID userId) {
            this.tripId = tripId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Key key)) {
                return false;
            }
            return Objects.equals(tripId, key.tripId) && Objects.equals(userId, key.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(tripId, userId);
        }
    }
}
