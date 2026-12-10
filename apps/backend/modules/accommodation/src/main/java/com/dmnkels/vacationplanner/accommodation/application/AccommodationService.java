package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripPlaces;
import com.dmnkels.vacationplanner.common.domain.TripWriteLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Unterkunfts-Optionen einer Reise (#19) und – sobald gebucht – ihre Unterbringung (#20).
 *
 * <p>Jede Änderung nennt die tripId mit – eine Option aus einer anderen Reise gilt als „nicht
 * vorhanden“ (schützt vor ID-Raten, ADR-0007). Gebuchte Optionen sind die Unterkunft der Reise:
 * sie zählen über {@link TripBookingItems} für den Status „gebucht“ der Reise und lassen sich
 * nicht löschen, solange sie gebucht sind.
 *
 * <p>Für gebuchte Unterkünfte gilt: sie brauchen Check-in und Check-out, liegen im Reisezeitraum
 * (sobald die Reise einen hat) und überschneiden sich nicht mit einer anderen gebuchten
 * Unterkunft. Optionen, die noch zur Wahl stehen, dürfen sich ruhig überschneiden – genau dafür
 * werden sie verglichen.
 *
 * <p>Jede Änderung sperrt zuerst die Zeile der Reise ({@link TripWriteLock}) bis zum Commit: Parallele
 * Anfragen laufen nacheinander, und Prüfungen wie „Position = max + 1“ oder die Überschneidung sehen
 * immer den Stand des Vorgängers. Verstößt ein Commit trotzdem gegen einen Constraint der Datenbank,
 * antwortet der Server mit 409 ({@code GlobalExceptionHandler}).
 */
@Service
public class AccommodationService implements TripBookingItems, TripPlaces {

    /** Mehr als 50 Unterkünfte sieht sich niemand an – danach heißt es: zuerst verwerfen. */
    static final int MAX_OPTIONS_PER_TRIP = 50;

    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final AccommodationOptionRepository options;
    private final TripFacts trips;
    private final TripWriteLock lock;

    public AccommodationService(AccommodationOptionRepository options, TripFacts trips, TripWriteLock lock) {
        this.options = options;
        this.trips = trips;
        this.lock = lock;
    }

    /** Neue Optionen stehen am Ende der Reihenfolge und sind „im Blick“. */
    @Transactional
    public AccommodationOption add(UUID tripId, AccommodationOptionInput in) {
        lock.acquire(tripId);
        if (options.countByTripId(tripId) >= MAX_OPTIONS_PER_TRIP) {
            throw new IllegalStateException("Mehr als " + MAX_OPTIONS_PER_TRIP
                    + " Unterkunfts-Optionen passen nicht an eine Reise – verwirf zuerst eine.");
        }
        int position = options.findByTripId(tripId).stream().mapToInt(AccommodationOption::position).max().orElse(0) + 1;
        return options.save(new AccommodationOption(UUID.randomUUID(), tripId, in.name(), in.placeName(),
                in.latitude(), in.longitude(), in.link(), priced(tripId, in), in.freeCancellationUntil(),
                in.cancellationTerms(), in.board(), in.notes(), in.stay(), position, OptionStatus.WATCHING,
                Instant.now()));
    }

    /** Alle Optionen der Reise in ihrer Reihenfolge. */
    @Transactional(readOnly = true)
    public List<AccommodationOption> list(UUID tripId) {
        return options.findByTripId(tripId);
    }

    /** Ersetzt alle Details; Status, Position und Anlegezeitpunkt bleiben. */
    @Transactional
    public AccommodationOption update(UUID tripId, UUID optionId, AccommodationOptionInput in) {
        lock.acquire(tripId);
        AccommodationOption current = load(tripId, optionId);
        return options.save(checked(tripId, new AccommodationOption(current.id(), current.tripId(), in.name(),
                in.placeName(), in.latitude(), in.longitude(), in.link(), priced(tripId, in),
                in.freeCancellationUntil(), in.cancellationTerms(), in.board(), in.notes(), in.stay(),
                current.position(), current.status(), current.createdAt())));
    }

    /**
     * Jeder Statuswechsel ist erlaubt – auch zurück von „gebucht“, etwa nach einer Stornierung.
     * „Gebucht“ verlangt einen passenden Zeitraum.
     */
    @Transactional
    public AccommodationOption changeStatus(UUID tripId, UUID optionId, OptionStatus target) {
        lock.acquire(tripId);
        return options.save(checked(tripId, load(tripId, optionId).withStatus(target)));
    }

    /** Speichert die Reihenfolge: {@code orderedIds} muss genau die Optionen der Reise enthalten. */
    @Transactional
    public void reorder(UUID tripId, List<UUID> orderedIds) {
        lock.acquire(tripId);
        List<AccommodationOption> all = options.findByTripId(tripId);
        List<UUID> known = all.stream().map(AccommodationOption::id).toList();
        boolean sameSet = orderedIds.size() == all.size()
                && new HashSet<>(orderedIds).size() == orderedIds.size()
                && new HashSet<>(orderedIds).equals(new HashSet<>(known));
        if (!sameSet) {
            throw new IllegalArgumentException(
                    "Die Reihenfolge muss genau die Unterkünfte der Reise enthalten – die Ansicht ist veraltet, bitte neu laden.");
        }
        for (int i = 0; i < orderedIds.size(); i++) {
            AccommodationOption option = all.get(known.indexOf(orderedIds.get(i)));
            if (option.position() != i + 1) {
                options.save(option.atPosition(i + 1));
            }
        }
    }

    @Transactional
    public void remove(UUID tripId, UUID optionId) {
        lock.acquire(tripId);
        AccommodationOption option = load(tripId, optionId);
        if (option.isBooked()) {
            throw new IllegalStateException("Diese Unterkunft ist gebucht und gehört damit zur Reise – "
                    + "zum Löschen zuerst den Status ändern (z. B. „verworfen“ nach einer Stornierung).");
        }
        options.deleteById(option.id());
    }

    /** Räumt die Optionen eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        options.deleteByTripId(tripId);
    }

    /** Gebuchte Optionen sind die Unterkünfte der Reise (Port für den Status „gebucht“, #15). */
    /** Unterkünfte mit Koordinaten, die nicht verworfen sind – für das Vorabholen der Listen in der Nähe. */
    @Override
    @Transactional(readOnly = true)
    public List<Spot> spotsOf(UUID tripId) {
        return options.findByTripId(tripId).stream()
                .filter(o -> o.status() != OptionStatus.DISCARDED && o.latitude() != null && o.longitude() != null)
                .map(o -> new Spot(o.latitude().doubleValue(), o.longitude().doubleValue()))
                .distinct()
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countAccommodations(UUID tripId) {
        return options.countBookedByTripId(tripId);
    }

    @Override
    public long countRoutes(UUID tripId) {
        return 0;
    }

    /**
     * Gebuchte Unterkünfte brauchen einen Zeitraum im Reisezeitraum, der keine andere gebuchte
     * Unterkunft schneidet. Alles andere darf offen bleiben.
     */
    private AccommodationOption checked(UUID tripId, AccommodationOption option) {
        problem(tripId, option).ifPresent(reason -> {
            throw new IllegalArgumentException(reason);
        });
        return option;
    }

    /**
     * Warum sich die Option nicht als „gebucht“ führen lässt – leer, wenn es geht. Wirft nichts: Der Import (#114)
     * fragt vorher, statt eine Ausnahme abzufangen, die die laufende Transaktion schon als „nur Rollback“ markiert hätte.
     */
    @Transactional
    public Optional<String> whyNotBookable(UUID tripId, UUID optionId) {
        return problem(tripId, load(tripId, optionId).withStatus(OptionStatus.BOOKED));
    }

    private Optional<String> problem(UUID tripId, AccommodationOption option) {
        if (!option.isBooked()) {
            return Optional.empty();
        }
        StayDetails stay = option.stay();
        if (!stay.isDated()) {
            return Optional.of(
                    "Gebuchte Unterkünfte brauchen Check-in und Check-out – sonst ist nicht klar, welche Unterkunft wann gilt.");
        }
        TripFact fact = trips.factOfOrDefault(tripId);
        if (fact.hasPeriod() && !stay.isWithin(fact.startDate(), fact.endDate())) {
            return Optional.of("Der Zeitraum liegt nicht im Reisezeitraum ("
                    + GERMAN_DATE.format(fact.startDate()) + " bis " + GERMAN_DATE.format(fact.endDate()) + ").");
        }
        return options.findByTripId(tripId).stream()
                .filter(o -> !o.id().equals(option.id()) && o.isBooked() && o.stay().overlaps(stay))
                .findFirst()
                .map(other -> "Der Zeitraum überschneidet sich mit der gebuchten Unterkunft „"
                        + other.name() + "“ – eine Nacht wohnt man nur an einem Ort.");
    }

    /** Preis prüfen und an die Reiserwährung binden (fehlende Währung = Reiserwährung). */
    private OptionPrice priced(UUID tripId, AccommodationOptionInput in) {
        String tripCurrency = trips.factOfOrDefault(tripId).currency();
        return OptionPrice.of(in.amount(), in.priceUnit(), in.nights(), in.currency(), in.exchangeRate())
                .inTripCurrency(tripCurrency);
    }

    private AccommodationOption load(UUID tripId, UUID optionId) {
        return options.findById(optionId)
                .filter(o -> o.tripId().equals(tripId))
                .orElseThrow(() -> new AccommodationOptionNotFoundException(optionId));
    }
}
