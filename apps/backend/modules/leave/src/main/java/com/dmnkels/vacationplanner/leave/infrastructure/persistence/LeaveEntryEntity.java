package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/** Ein selbst eingetragener Tag einer Person (Tabelle {@code leave_entries}, #33). */
@Entity
@Table(name = "leave_entries", schema = "leave")
public class LeaveEntryEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(name = "entry_date", nullable = false)
    private LocalDate date;

    private String kind;

    private String note;

    public LeaveEntryEntity() {
    }

    public LeaveEntryEntity(UUID id, UUID userId, LocalDate date, String kind, String note) {
        this.id = id;
        this.userId = userId;
        this.date = date;
        this.kind = kind;
        this.note = note;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public LocalDate getDate() { return date; }
    public String getKind() { return kind; }
    public String getNote() { return note; }
}
