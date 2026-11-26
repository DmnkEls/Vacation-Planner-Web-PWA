package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.common.domain.AggregateRoot;
import com.dmnkels.vacationplanner.trips.domain.event.TripCreated;
import com.dmnkels.vacationplanner.trips.domain.event.TripDeleted;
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
    private Double latitude;
    private Double longitude;
    /** Optimistic-Locking-Version aus der Persistenz (null = noch nicht gespeichert). */
    private Long version;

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
        requireTitle(title);
        requireCurrency(currency);
        requireValidPeriod(startDate, endDate);
        var trip = new Trip(id, title, destination, startDate, endDate,
                TripStatus.DRAFT, currency, organizerId, PaymentTerms.empty());
        trip.registerEvent(new TripCreated(id, organizerId, UUID.randomUUID(), Instant.now(), title));
        return trip;
    }

    /** Rekonstruktion aus Persistenz (ohne neues Event), inkl. Koordinaten des Reiseziels. */
    public static Trip rehydrate(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                                 TripStatus status, String currency, UUID organizerId, PaymentTerms paymentTerms,
                                 Double latitude, Double longitude, Long version) {
        Trip trip = new Trip(id, title, destination, startDate, endDate, status, currency, organizerId, paymentTerms);
        trip.latitude = latitude;
        trip.longitude = longitude;
        trip.version = version;
        return trip;
    }

    /** Rekonstruktion aus Persistenz (ohne neues Event). */
    public static Trip rehydrate(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                                 TripStatus status, String currency, UUID organizerId, PaymentTerms paymentTerms) {
        return new Trip(id, title, destination, startDate, endDate, status, currency, organizerId, paymentTerms);
    }

    /** Vollständiges Ersetzen der Stammdaten (PUT-Semantik): der Titel ist Pflicht. */
    public void update(String title, String destination, LocalDate startDate, LocalDate endDate) {
        if (status == TripStatus.PUBLISHED) {
            throw new IllegalStateException("Ein veröffentlichter Trip kann nicht mehr bearbeitet werden.");
        }
        requireTitle(title);
        requireValidPeriod(startDate, endDate);
        this.title = title;
        this.destination = destination;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    /**
     * Setzt die Koordinaten des Reiseziels (für Wetter/Karte). Entweder beide oder keine;
     * {@code null} entfernt sie. Gehört zur PUT-Semantik von {@link #update}.
     */
    public void locate(Double latitude, Double longitude) {
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("Breiten- und Längengrad müssen zusammen angegeben werden.");
        }
        if (latitude != null && (!(latitude >= -90 && latitude <= 90) || !(longitude >= -180 && longitude <= 180))) {
            throw new IllegalArgumentException("Ungültige Koordinaten (Breite −90…90, Länge −180…180).");
        }
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void publish() {
        if (status != TripStatus.DRAFT) {
            throw new IllegalStateException("Nur ein Trip im Status DRAFT kann veröffentlicht werden.");
        }
        this.status = TripStatus.PUBLISHED;
        registerEvent(new TripPublished(id, UUID.randomUUID(), Instant.now()));
    }

    /** Markiert den Trip als gelöscht und meldet das an abhängige Module. */
    public void delete() {
        registerEvent(new TripDeleted(id, UUID.randomUUID(), Instant.now()));
    }

    public void definePaymentTerms(PaymentTerms terms) {
        this.paymentTerms = terms == null ? PaymentTerms.empty() : terms;
    }

    private static void requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Der Titel darf nicht leer sein.");
        }
    }

    private static void requireCurrency(String currency) {
        if (!currency.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Die Währung muss ein ISO-4217-Code sein (z. B. EUR).");
        }
    }

    private static void requireValidPeriod(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("Das Enddatum darf nicht vor dem Startdatum liegen.");
        }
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
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public Long getVersion() { return version; }

    @Override
    public String toString() {
        return "Trip{id=" + id + ", title='" + title + "', status=" + status + '}';
    }
}
