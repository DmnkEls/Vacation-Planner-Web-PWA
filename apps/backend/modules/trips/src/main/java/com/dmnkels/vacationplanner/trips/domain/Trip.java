package com.dmnkels.vacationplanner.trips.domain;

import com.dmnkels.vacationplanner.common.domain.AggregateRoot;
import com.dmnkels.vacationplanner.trips.domain.event.TripCreated;
import com.dmnkels.vacationplanner.trips.domain.event.TripDeleted;
import com.dmnkels.vacationplanner.trips.domain.event.TripStatusChanged;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Trip-Aggregat (Root). Kapselt Invarianten wie gültige Zeiträume,
 * Statuswechsel (#15) und mögliche Zeiträume (#17) und sammelt Domain-Events.
 * JavaBean-Getter, damit Mapper (MapStruct) zuverlässig arbeiten.
 */
public class Trip extends AggregateRoot {

    /** Obergrenze für mögliche Zeiträume je Reise – mehr als ein Dutzend Alternativen hilft niemandem. */
    static final int MAX_PERIOD_OPTIONS = 12;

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
    /**
     * Mögliche Zeiträume (#17) – nur bei IDEA und RESERVED, höchstens einer bevorzugt. Bei einer Idee
     * ist der bevorzugte Zeitraum zugleich Start und Ende der Reise. Werden über den Port
     * {@link TripPeriodOptionRepository} geladen und als Ganzes ersetzt.
     */
    private final List<PeriodOption> periodOptions = new ArrayList<>();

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
        if (startDate != null && endDate != null) {
            // Der Zeitraum einer Idee ist immer ihr bevorzugter möglicher Zeitraum (#17)
            trip.periodOptions.add(new PeriodOption(defaultOptionId(id), startDate, endDate, true));
        }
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
        if (allowsPeriodOptions()) {
            // Zeitraum der Reise = bevorzugter Zeitraum, solange es Möglichkeiten gibt (#17, #18)
            alignPeriodOptions(startDate, endDate);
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
        if (target == TripStatus.PLANNED) {
            // Der Zeitraum steht jetzt – die übrigen Möglichkeiten entfallen (#18)
            periodOptions.clear();
        }
        status = target;
        if (startDate != null && endDate != null && (target == TripStatus.IDEA || target == TripStatus.RESERVED)) {
            // Reservierung aufheben ohne Datenverlust: der bisherige Zeitraum bleibt als bevorzugte Möglichkeit.
            // Bei der Rückkehr von „festgelegt“ zu „reserviert“ wird er genauso wieder der bevorzugte.
            preferOrAddPeriod(startDate, endDate);
        }
        registerEvent(new TripStatusChanged(id, from.name(), target.name(), UUID.randomUUID(), Instant.now()));
    }

    // --- mögliche Zeiträume (#17) ---

    /**
     * Fügt einen möglichen Zeitraum hinzu. Ist er bevorzugt, verliert jeder andere diese Markierung.
     *
     * @throws IllegalStateException bei fest gelegten, gebuchten oder archivierten Reisen
     * @throws IllegalArgumentException bei ungültigem oder doppeltem Zeitraum oder zu vielen Möglichkeiten
     */
    public PeriodOption addPeriodOption(UUID optionId, LocalDate startDate, LocalDate endDate, boolean preferred) {
        requirePeriodOptionsAllowed();
        PeriodOption option = new PeriodOption(optionId, startDate, endDate, preferred);
        if (periodOptions.stream().anyMatch(o -> o.spans(startDate, endDate))) {
            throw new IllegalArgumentException("Dieser Zeitraum ist schon als Möglichkeit gespeichert.");
        }
        if (preferred) {
            demoteAll();
        }
        addMakingRoom(option);
        if (allowsPeriodOptions()) {
            syncPeriodFromPreferred();
        }
        return option;
    }

    /**
     * Markiert einen möglichen Zeitraum als bevorzugt (oder nimmt die Markierung zurück); ist er
     * bevorzugt, verliert jeder andere sie.
     */
    public void setPeriodOptionPreferred(UUID optionId, boolean preferred) {
        requirePeriodOptionsAllowed();
        PeriodOption option = periodOption(optionId);
        if (!preferred && status == TripStatus.RESERVED && option.preferred()) {
            throw new IllegalStateException(
                    "Eine reservierte Reise braucht einen bevorzugten Zeitraum – markiere stattdessen einen anderen.");
        }
        if (preferred) {
            demoteAll();
        }
        replaceOption(option.withPreferred(preferred));
        if (allowsPeriodOptions()) {
            syncPeriodFromPreferred();
        }
    }

    /**
     * Entfernt einen möglichen Zeitraum; bei Ideen und reservierten Reisen rückt damit auch ihr Zeitraum,
     * wenn er bevorzugt war – bei einer reservierten Reise wird genau das verboten.
     */
    public void removePeriodOption(UUID optionId) {
        requirePeriodOptionsAllowed();
        if (status == TripStatus.RESERVED && periodOption(optionId).preferred()) {
            throw new IllegalStateException(
                    "Der reservierte Zeitraum lässt sich nicht entfernen – reserviere zuerst einen anderen.");
        }
        periodOptions.removeIf(o -> o.id().equals(optionId));
        if (allowsPeriodOptions()) {
            syncPeriodFromPreferred();
        }
    }

    public Optional<PeriodOption> findPeriodOption(UUID optionId) {
        return periodOptions.stream().filter(o -> o.id().equals(optionId)).findFirst();
    }

    /** Rekonstruktion aus der Persistenz: hängt die gespeicherten Möglichkeiten an und stellt die Regel
     * „der Zeitraum einer Idee oder reservierten Reise ist ihr bevorzugter Zeitraum“ auch für ältere Daten her. Optionen aus
     * früheren Statusständen werden ignoriert, sobald die Reise fest gelegt ist.
     */
    public void attachPeriodOptions(List<PeriodOption> options) {
        periodOptions.clear();
        if (!allowsPeriodOptions()) {
            return;
        }
        periodOptions.addAll(options);
        if (startDate == null || endDate == null) {
            return;
        }
        PeriodOption preferred = periodOptions.stream().filter(PeriodOption::preferred).findFirst().orElse(null);
        if (preferred == null) {
            // Reise mit Zeitraum, aber ohne bevorzugten (vor #17 angelegt oder beim Zurückstufen aus
            // „festgelegt“): der passende wird bevorzugt, fehlt er, wird er angelegt
            periodOptions.stream().filter(o -> o.spans(startDate, endDate)).findFirst().ifPresentOrElse(
                    matching -> setPeriodOptionPreferred(matching.id(), true),
                    () -> periodOptions.add(new PeriodOption(defaultOptionId(id), startDate, endDate, true)));
        } else if (!preferred.spans(startDate, endDate)) {
            // der Zeitraum der Reise folgt dem bevorzugten
            syncPeriodFromPreferred();
        }
    }

    /** Feste ID für den Zeitraum, mit dem eine Reise angelegt wurde – so bleibt sie über mehrere Ladevorgänge identisch. */
    static UUID defaultOptionId(UUID tripId) {
        return UUID.nameUUIDFromBytes(("trip-period:" + tripId).getBytes(StandardCharsets.UTF_8));
    }

    private void requirePeriodOptionsAllowed() {
        if (!allowsPeriodOptions()) {
            throw new IllegalStateException(
                    "Mögliche Zeiträume lassen sich nur bei Ideen und reservierten Reisen ändern.");
        }
    }

    private boolean allowsPeriodOptions() {
        return status == TripStatus.IDEA || status == TripStatus.RESERVED;
    }

    private PeriodOption periodOption(UUID optionId) {
        return findPeriodOption(optionId)
                .orElseThrow(() -> new NoSuchElementException("Möglicher Zeitraum nicht gefunden: " + optionId));
    }

    private void replaceOption(PeriodOption replacement) {
        for (int i = 0; i < periodOptions.size(); i++) {
            if (periodOptions.get(i).id().equals(replacement.id())) {
                periodOptions.set(i, replacement);
                return;
            }
        }
    }

    private void demoteAll() {
        periodOptions.replaceAll(o -> o.preferred() ? o.withPreferred(false) : o);
    }

    /** Fügt eine Option hinzu; ist die Liste voll, weicht die älteste nicht bevorzugte Alternative. */
    private void addMakingRoom(PeriodOption option) {
        if (periodOptions.size() >= MAX_PERIOD_OPTIONS) {
            // voll: die älteste nicht bevorzugte Alternative weicht
            PeriodOption oldest = periodOptions.stream().filter(o -> !o.preferred()).findFirst().orElse(null);
            if (oldest == null) {
                throw new IllegalArgumentException("Bitte zuerst einen möglichen Zeitraum entfernen – mehr als "
                        + MAX_PERIOD_OPTIONS + " passen nicht.");
            }
            periodOptions.remove(oldest);
        }
        periodOptions.add(option);
    }

    /** Idee und reserviert: Start und Ende der Reise folgen dem bevorzugten Zeitraum (ohne bevorzugten
     *  gibt es keinen Zeitraum – bei reservierten Reisen schließt das Aggregat das aus). */
    private void syncPeriodFromPreferred() {
        PeriodOption preferred = periodOptions.stream().filter(PeriodOption::preferred).findFirst().orElse(null);
        if (preferred == null) {
            startDate = null;
            endDate = null;
        } else {
            startDate = preferred.startDate();
            endDate = preferred.endDate();
        }
    }

    /**
     * PUT auf eine Idee: der gewünschte Zeitraum wird ihr bevorzugter. Passt eine vorhandene Möglichkeit,
     * wird sie bevorzugt; sonst bekommt der bisher bevorzugte Zeitraum die neuen Daten – oder es entsteht
     * ein neuer bevorzugter Zeitraum. Ohne Zeitraum gibt es auch keinen bevorzugten mehr.
     */
    private void alignPeriodOptions(LocalDate newStart, LocalDate newEnd) {
        if (newStart == null && newEnd == null) {
            demoteAll();
            return;
        }
        if (newStart == null || newEnd == null) {
            return;
        }
        Optional<PeriodOption> matching = periodOptions.stream().filter(o -> o.spans(newStart, newEnd)).findFirst();
        Optional<PeriodOption> preferred = periodOptions.stream().filter(PeriodOption::preferred).findFirst();
        if (matching.isPresent()) {
            setPeriodOptionPreferred(matching.get().id(), true);
        } else if (preferred.isPresent()) {
            replaceOption(preferred.get().withPeriod(newStart, newEnd));
        } else {
            addPeriodOption(UUID.randomUUID(), newStart, newEnd, true);
        }
    }

    /** Der übergebene Zeitraum wird der bevorzugte: vorhandene Möglichkeit markieren, sonst neu anlegen. */
    private void preferOrAddPeriod(LocalDate start, LocalDate end) {
        Optional<PeriodOption> matching = periodOptions.stream().filter(o -> o.spans(start, end)).findFirst();
        if (matching.isPresent()) {
            setPeriodOptionPreferred(matching.get().id(), true);
        } else {
            addPeriodOption(UUID.randomUUID(), start, end, true);
        }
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
    public List<PeriodOption> getPeriodOptions() { return List.copyOf(periodOptions); }

    @Override
    public String toString() {
        return "Trip{id=" + id + ", title='" + title + "', status=" + status + '}';
    }
}
