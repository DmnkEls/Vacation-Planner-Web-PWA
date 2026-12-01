package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Composite key für ReminderSentEntity (tripId, kind, referenceId, dueOn, daysBefore). */
public class ReminderSentKey implements Serializable {
    private UUID tripId;
    private String kind;
    private UUID referenceId;
    private LocalDate dueOn;
    private int leadDays;

    public ReminderSentKey() {
    }

    public ReminderSentKey(UUID tripId, String kind, UUID referenceId, LocalDate dueOn, int daysBefore) {
        this.tripId = tripId;
        this.kind = kind;
        this.referenceId = referenceId;
        this.dueOn = dueOn;
        this.leadDays = daysBefore;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public UUID getReferenceId() { return referenceId; }
    public void setReferenceId(UUID referenceId) { this.referenceId = referenceId; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate dueOn) { this.dueOn = dueOn; }
    public int getLeadDays() { return leadDays; }
    public void setLeadDays(int leadDays) { this.leadDays = leadDays; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReminderSentKey that)) return false;
        return leadDays == that.leadDays && Objects.equals(tripId, that.tripId)
                && Objects.equals(kind, that.kind) && Objects.equals(referenceId, that.referenceId)
                && Objects.equals(dueOn, that.dueOn);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripId, kind, referenceId, dueOn, leadDays);
    }
}
