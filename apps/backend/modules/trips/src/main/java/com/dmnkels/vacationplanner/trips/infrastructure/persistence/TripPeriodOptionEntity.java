package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Möglicher Zeitraum einer Reise (#17). Bewusst ohne JPA-Beziehung zur {@link TripEntity}: die Optionen
 * werden über den Port {@code TripPeriodOptionRepository} als Ganzes ersetzt, die Datenbank löscht sie
 * beim Löschen der Reise (ON DELETE CASCADE).
 */
@Entity
@Table(name = "trip_period_options", schema = "trips")
public class TripPeriodOptionEntity {

    @Id
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(nullable = false)
    private boolean preferred;

    public TripPeriodOptionEntity() {
    }

    public TripPeriodOptionEntity(UUID id, UUID tripId, LocalDate startDate, LocalDate endDate, boolean preferred) {
        this.id = id;
        this.tripId = tripId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.preferred = preferred;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public boolean isPreferred() { return preferred; }
    public void setPreferred(boolean preferred) { this.preferred = preferred; }
}
