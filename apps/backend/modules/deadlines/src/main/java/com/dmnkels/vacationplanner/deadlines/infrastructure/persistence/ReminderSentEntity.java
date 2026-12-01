package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Bereits ausgelöste Erinnerung im Schema {@code deadlines}: Reise, Frist, Fälligkeit und Abstand sind eindeutig. */
@Entity
@Table(name = "reminder_sent", schema = "deadlines")
@IdClass(ReminderSentKey.class)
public class ReminderSentEntity {
    @Id
    private UUID tripId;
    @Id
    private String kind;
    @Id
    private UUID referenceId;
    @Id
    private LocalDate dueOn;
    /** Abstand in Tagen; anders benannt als die Spalte, weil Spring Data „DaysBefore“ als „days Before“ läse. */
    @Id
    @Column(name = "days_before")
    private int leadDays;
    private Instant sentAt;

    public ReminderSentEntity() {
    }

    public ReminderSentEntity(UUID tripId, String kind, UUID referenceId, LocalDate dueOn, int daysBefore,
                              Instant sentAt) {
        this.tripId = tripId;
        this.kind = kind;
        this.referenceId = referenceId;
        this.dueOn = dueOn;
        this.leadDays = daysBefore;
        this.sentAt = sentAt;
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
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
