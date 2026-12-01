package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite key für DeadlineDoneEntity (tripId, kind, referenceId). */
public class DeadlineDoneKey implements Serializable {
    private UUID tripId;
    private String kind;
    private UUID referenceId;

    public DeadlineDoneKey() {
    }

    public DeadlineDoneKey(UUID tripId, String kind, UUID referenceId) {
        this.tripId = tripId;
        this.kind = kind;
        this.referenceId = referenceId;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public UUID getReferenceId() { return referenceId; }
    public void setReferenceId(UUID referenceId) { this.referenceId = referenceId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DeadlineDoneKey that)) return false;
        return Objects.equals(tripId, that.tripId) && Objects.equals(kind, that.kind)
                && Objects.equals(referenceId, that.referenceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripId, kind, referenceId);
    }
}
