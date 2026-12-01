package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.util.UUID;

/** Ein eingestellter Erinnerungs-Abstand einer Reise im Schema {@code deadlines}; eine Zeile je Abstand. */
@Entity
@Table(name = "reminder_offsets", schema = "deadlines")
@IdClass(ReminderOffsetKey.class)
public class ReminderOffsetEntity {
    @Id
    private UUID tripId;
    @Id
    private int daysBefore;

    public ReminderOffsetEntity() {
    }

    public ReminderOffsetEntity(UUID tripId, int daysBefore) {
        this.tripId = tripId;
        this.daysBefore = daysBefore;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public int getDaysBefore() { return daysBefore; }
    public void setDaysBefore(int daysBefore) { this.daysBefore = daysBefore; }
}
