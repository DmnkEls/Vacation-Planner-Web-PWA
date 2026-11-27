package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.common.domain.AggregateRoot;
import com.dmnkels.vacationplanner.trips.domain.event.TripCreated;
import com.dmnkels.vacationplanner.trips.domain.event.TripDeleted;
import com.dmnkels.vacationplanner.trips.domain.event.TripStatusChanged;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Trip-Aggregat (Root). Kapselt Invarianten wie gültige Zeiträume und
 * Statuswechsel (#15) und sammelt Domain-Events. JavaBean-Getter, damit Mapper
 * (MapStruct) zuverlässig arbeiten.
 */
public class Trip extends AggregateRoot {

    /** Hinweis, wenn der Zeitraum einer gebuchten Reise ohne Bestätigung geändert werden soll. */
    static final String CONFIRM_PERIOD_CHANGE =
            "Der Zeitraum einer gebuchten Reise ist geschützt. Zum Ändern bitte bestätigen (confirmPeriodChange).";

    /**
     * Was für einen Statuswechsel schon da sein muss. Die Zahlen zu Unterkünften und Strecken
     * liefern die Module dafür über den Port {@link TripBookingItems}.
     */
    public record StatusRequirements(boolean hasPeriod, long accommodations, long routes) {

        public static final StatusRequirements NONE = new StatusRequirements(false, 0, 0);
    }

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

    /** Factory: neuer Trip im Status IDEA; registriert TripCreated. */
    public static Trip create(UUID id, String title, String destination, LocalDate startDate, LocalDate endDate,
                              String currency, UUID organizerId) {
        requireTitle(title);
        requireCurrency(currency);
        requireValidPeriod(startDate, endDate);
        var trip = new Trip(id, title, destination, startDate, endDate,
                TripStatus.IDEA, currency, organizerId, PaymentTerms.empty());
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

    /**
     * Vollständiges Ersetzen der Stammdaten (PUT-Semantik): der Titel ist Pflicht. Eine gebuchte
     * Reise bleibt bearbeitbar; nur ihr Zeitraum ist geschützt und lässt sich bewusst ändern
     * ({@link #update(String, String, LocalDate, LocalDate, boolean)}).
     */
    public void update(String title, String destination, LocalDate startDate, LocalDate endDate) {
        update(title, destination, startDate, endDate, false);
    }

    public void update(String title, String destination, LocalDate startDate, LocalDate endDate,
                       boolean confirmPeriodChange) {
        if (!status.isEditable()) {
            throw new IllegalStateException(
                    "Ein archivierter Trip kann nicht bearbeitet werden – bitte zuerst reaktivieren.");
        }
        requireTitle(title);
        requireValidPeriod(startDate, endDate);
        if (status.needsPeriod() && (startDate == null || endDate == null)) {
            throw new IllegalArgumentException(
                    "Ab dem Status " + status + " braucht die Reise einen Zeitraum (Start und Ende).");
        }
        if (status == TripStatus.BOOKED && !confirmPeriodChange && periodDiffers(startDate, endDate)) {
            throw new IllegalArgumentException(CONFIRM_PERIOD_CHANGE);
        }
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

    /**
     * Wechselt in den Zielstatus, wenn der Übergang erlaubt ist und die Regeln des Ziels erfüllt sind
     * (reservieren und festlegen brauchen einen Zeitraum, buchen eine Unterkunft oder Strecke).
     *
     * @throws IllegalArgumentException bei einem ungültigen Übergang oder fehlender Voraussetzung
     */
    public void moveTo(TripStatus target, StatusRequirements requirements) {
        if (!status.canMoveTo(target)) {
            throw new IllegalArgumentException(
                    "Wechsel von " + status + " zu " + target + " ist nicht erlaubt.");
        }
        switch (target) {
            case RESERVED -> {
                if (!requirements.hasPeriod()) {
                    throw new IllegalArgumentException(
                            "Reservieren geht erst mit einem Zeitraum (Start und Ende).");
                }
            }
            case PLANNED -> {
                if (!requirements.hasPeriod()) {
                    throw new IllegalArgumentException(
                            "Festlegen geht erst mit einem festen Zeitraum (Start und Ende).");
                }
            }
            case BOOKED -> {
                if (requirements.accommodations() == 0 && requirements.routes() == 0) {
                    throw new IllegalArgumentException(
                            "Buchen geht erst mit mindestens einer Unterkunft oder Strecke.");
                }
            }
            default -> {
                // IDEA und ARCHIVED brauchen nichts Besonderes
            }
        }
        TripStatus from = status;
        status = target;
        registerEvent(new TripStatusChanged(id, from.name(), target.name(), UUID.randomUUID(), Instant.now()));
    }

    /** Markiert den Trip als gelöscht und meldet das an abhängige Module. */
    public void delete() {
        registerEvent(new TripDeleted(id, UUID.randomUUID(), Instant.now()));
    }

    public void definePaymentTerms(PaymentTerms terms) {
        this.paymentTerms = terms == null ? PaymentTerms.empty() : terms;
    }

    private boolean periodDiffers(LocalDate newStart, LocalDate newEnd) {
        return !Objects.equals(newStart, startDate) || !Objects.equals(newEnd, endDate);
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
