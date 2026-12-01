package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite key für ReminderOffsetEntity (tripId, daysBefore). */
public class ReminderOffsetKey implements Serializable {
    private UUID tripId;
    private int daysBefore;

    public ReminderOffsetKey() {
    }

    public ReminderOffsetKey(UUID tripId, int daysBefore) {
        this.tripId = tripId;
        this.daysBefore = daysBefore;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public int getDaysBefore() { return daysBefore; }
    public void setDaysBefore(int daysBefore) { this.daysBefore = daysBefore; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ReminderOffsetKey that)) return false;
        return daysBefore == that.daysBefore && Objects.equals(tripId, that.tripId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripId, daysBefore);
    }
}
