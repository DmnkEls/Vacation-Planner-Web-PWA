package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite key für ParticipantEntity (tripId, userId). */
public class ParticipantId implements Serializable {
    private UUID tripId;
    private UUID userId;

    public ParticipantId() {
    }

    public ParticipantId(UUID tripId, UUID userId) {
        this.tripId = tripId;
        this.userId = userId;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ParticipantId that)) return false;
        return Objects.equals(tripId, that.tripId) && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripId, userId);
    }
}
