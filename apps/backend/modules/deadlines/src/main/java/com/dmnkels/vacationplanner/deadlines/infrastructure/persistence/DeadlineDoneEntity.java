package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Häkchen einer Frist im Schema {@code deadlines}: Art und fachliche Id zusammen mit der Reise sind eindeutig. */
@Entity
@Table(name = "deadline_done", schema = "deadlines")
@IdClass(DeadlineDoneKey.class)
public class DeadlineDoneEntity {
    @Id
    private UUID tripId;
    @Id
    private String kind;
    @Id
    private UUID referenceId;
    private LocalDate doneOn;
    private UUID doneBy;
    private Instant doneAt;

    public DeadlineDoneEntity() {
    }

    public DeadlineDoneEntity(UUID tripId, String kind, UUID referenceId, LocalDate doneOn, UUID doneBy,
                              Instant doneAt) {
        this.tripId = tripId;
        this.kind = kind;
        this.referenceId = referenceId;
        this.doneOn = doneOn;
        this.doneBy = doneBy;
        this.doneAt = doneAt;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public UUID getReferenceId() { return referenceId; }
    public void setReferenceId(UUID referenceId) { this.referenceId = referenceId; }
    public LocalDate getDoneOn() { return doneOn; }
    public void setDoneOn(LocalDate doneOn) { this.doneOn = doneOn; }
    public UUID getDoneBy() { return doneBy; }
    public void setDoneBy(UUID doneBy) { this.doneBy = doneBy; }
    public Instant getDoneAt() { return doneAt; }
    public void setDoneAt(Instant doneAt) { this.doneAt = doneAt; }
}
