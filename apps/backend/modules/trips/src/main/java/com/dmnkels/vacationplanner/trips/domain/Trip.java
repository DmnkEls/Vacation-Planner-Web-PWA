package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.common.domain.AggregateRoot;
import com.dmnkels.vacationplanner.trips.domain.event.TripCreated;
import com.dmnkels.vacationplanner.trips.domain.event.TripPublished;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Trip-Aggregat (Root). Kapselt Invarianten wie gültige Zeiträume und
 * Statuswechsel und sammelt Domain-Events. JavaBean-Getter, damit Mapper
 * (MapStruct) zuverlässig arbeiten.
 */
public class Trip extends AggregateRoot {

    private final UUID id;
    private String title;
    private String destination;
    private LocalDate startDate;
    private LocalDate endDate;
    private TripStatus status;
    private final String currency;
    private final UUID organizerId;
    private PaymentTerms paymentTerms;

    private Trip(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                 TripStatus status, String currency, UUID organizerId, PaymentTerms paymentTerms) {
        this.id = Objects.requireNonNull(id, "id");
        this.title = title;
        this.destination = destination;
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = Objects.requireNonNull(status, "status");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.organizerId = Objects.requireNonNull(organizerId, "organizerId");
        this.paymentTerms = paymentTerms == null ? PaymentTerms.empty() : paymentTerms;
    }

    /** Factory: neuer Trip im Status DRAFT; registriert TripCreated. */
    public static Trip create(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                              String currency, UUID organizerId) {
        var trip = new Trip(id, title, destination, startDate, endDate,
                TripStatus.DRAFT, currency, organizerId, PaymentTerms.empty());
        trip.registerEvent(new TripCreated(id, organizerId, UUID.randomUUID(), Instant.now(), title));
        return trip;
    }

    /** Rekonstruktion aus Persistenz (ohne neues Event). */
    public static Trip rehydrate(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                                 TripStatus status, String currency, UUID organizerId, PaymentTerms paymentTerms) {
        return new Trip(id, title, destination, startDate, endDate, status, currency, organizerId, paymentTerms);
    }

    public void update(String title, String destination, LocalDate startDate, LocalDate endDate) {
        if (status == TripStatus.PUBLISHED) {
            throw new IllegalStateException("Ein veröffentlichter Trip kann nicht mehr bearbeitet werden.");
        }
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDatum darf nicht vor dem Start-Datum liegen.");
        }
        this.title = title;
        this.destination = destination;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    public void publish() {
        if (status != TripStatus.DRAFT) {
            throw new IllegalStateException("Nur ein Trip im Status DRAFT kann veröffentlicht werden.");
        }
        this.status = TripStatus.PUBLISHED;
        registerEvent(new TripPublished(id, UUID.randomUUID(), Instant.now()));
    }

    public void definePaymentTerms(PaymentTerms terms) {
        this.paymentTerms = terms == null ? PaymentTerms.empty() : terms;
    }

    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public String getDestination() { return destination; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public TripStatus getStatus() { return status; }
    public String getCurrency() { return currency; }
    public UUID getOrganizerId() { return organizerId; }
    public PaymentTerms getPaymentTerms() { return paymentTerms; }

    @Override
    public String toString() {
        return "Trip{id=" + id + ", title='" + title + "', status=" + status + '}';
    }
}
