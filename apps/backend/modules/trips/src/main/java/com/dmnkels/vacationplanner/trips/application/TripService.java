package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.PeriodOption;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripStarter;
import com.dmnkels.vacationplanner.trips.domain.TripPeriodOptionRepository;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Use-Case-Schicht für Trips. Lädt/mutiert das {@link Trip}-Aggregat (inkl. seiner möglichen
 * Zeiträume, #17), persistiert es und veröffentlicht die dabei entstandenen Domain-Events über den EventBus.
 *
 * <p>Die Berechtigungsprüfung (wer darf was) passiert vor dem Aufruf im Controller über
 * {@link TripAccess}; der Owner wird hier synchron in derselben Transaktion angelegt
 * (ADR-0008), damit der Trip nie ohne Besitzer existiert.
 */
@Service
public class TripService {

    private final TripRepository trips;
    private final TripPeriodOptionRepository periods;
    private final EventBus events;
    private final TripAccess access;
    /** Zählt Unterkünfte und Strecken der Reise; leer, solange die Module dafür fehlen (#20, #21). */
    private final Iterable<TripBookingItems> bookingItems;
    /**
     * Module, die eine neue Reise befüllen (z. B. Packliste aus Standard-Vorlagen, #50) – in derselben
     * Transaktion wie das Anlegen, damit die Reise nie halb fertig ist.
     */
    private final Iterable<TripStarter> starters;

    /** Aggregat mit den dazugehörigen Möglichkeiten, wie sie geladen wurden – erkennt Änderungen daran. */
    private record Loaded(Trip trip, List<PeriodOption> options) {
    }

    public TripService(TripRepository trips, TripPeriodOptionRepository periods, EventBus events, TripAccess access,
                       List<TripBookingItems> bookingItems) {
        this(trips, periods, events, access, bookingItems, List.of());
    }

    public TripService(TripRepository trips, TripPeriodOptionRepository periods, EventBus events, TripAccess access,
                       List<TripBookingItems> bookingItems, List<TripStarter> starters) {
        this.trips = trips;
        this.periods = periods;
        this.events = events;
        this.access = access;
        this.bookingItems = bookingItems;
        this.starters = starters;
    }

    @Autowired
    public TripService(TripRepository trips, TripPeriodOptionRepository periods, EventBus events, TripAccess access,
                       org.springframework.beans.factory.ObjectProvider<TripBookingItems> bookingItems,
                       org.springframework.beans.factory.ObjectProvider<TripStarter> starters) {
        this.trips = trips;
        this.periods = periods;
        this.events = events;
        this.access = access;
        this.bookingItems = bookingItems;
        this.starters = starters;
    }

    @Transactional
    public Trip create(CreateTripCommand cmd) {
        Trip trip = Trip.create(
                UUID.randomUUID(),
                cmd.title(),
                cmd.destination(),
                cmd.startDate(),
                cmd.endDate(),
                cmd.currency() == null ? "EUR" : cmd.currency(),
                cmd.organizerId());
        trip.locate(cmd.latitude(), cmd.longitude());
        Trip saved = trips.save(trip);
        if (!trip.getPeriodOptions().isEmpty()) {
            // Der Zeitraum einer Idee ist ihr bevorzugter möglicher Zeitraum (#17) – gleich mitspeichern
            periods.replaceAll(saved.getId(), trip.getPeriodOptions());
            saved.attachPeriodOptions(trip.getPeriodOptions());
        }
        access.grantOwner(saved.getId(), cmd.organizerId());
        // Nach dem Owner (der Starter darf Rechte voraussetzen), vor dem Commit – wie ADR-0008.
        for (TripStarter starter : starters) {
            starter.onStart(saved.getId(), cmd.organizerId());
        }
        events.publishAll(trip.pullEvents());
        return saved;
    }

    @Transactional
    public Trip update(UUID id, UpdateTripCommand cmd) {
        Loaded loaded = loadWithPeriods(id);
        Trip trip = loaded.trip();
        if (cmd.version() != null && !cmd.version().equals(trip.getVersion())) {
            // Jemand anderes hat den Trip inzwischen geändert – nicht stillschweigend überschreiben
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(Trip.class, id);
        }
        trip.update(cmd.title(), cmd.destination(), cmd.startDate(), cmd.endDate(), cmd.confirmPeriodChange());
        trip.locate(cmd.latitude(), cmd.longitude());
        if (cmd.paymentTerms() != null) {
            trip.definePaymentTerms(cmd.paymentTerms());
        }
        return store(loaded);
    }

    /** Statuswechsel entlang des Statusmodells (#15); ungültige Wechsel lehnt das Aggregat ab (422). */
    @Transactional
    public Trip changeStatus(UUID id, TripStatus target) {
        return changeStatus(id, target, null);
    }

    /**
     * Reserviert die Reise wahlweise für einen der gesammelten Zeiträume (#18): der genannte wird der
     * bevorzugte und damit der reservierte Zeitraum – in einem Schritt, damit keine halbe Reservierung bleibt.
     *
     * @throws PeriodOptionNotFoundException wenn der Zeitraum nicht zu der Reise gehört
     * @throws IllegalArgumentException wenn ein Zeitraum zu einem anderen Zielstatus als RESERVED mitgegeben wird
     */
    @Transactional
    public Trip changeStatus(UUID id, TripStatus target, UUID periodId) {
        Loaded loaded = loadWithPeriods(id);
        Trip trip = loaded.trip();
        if (periodId != null) {
            if (target != TripStatus.RESERVED) {
                throw new IllegalArgumentException("Ein Zeitraum lässt sich nur beim Reservieren mitgeben.");
            }
            requirePeriod(trip, periodId);
            trip.setPeriodOptionPreferred(periodId, true);
        }
        Trip.StatusRequirements requirements = new Trip.StatusRequirements(
                trip.getStartDate() != null && trip.getEndDate() != null,
                countAccommodations(id),
                countRoutes(id));
        trip.moveTo(target, requirements);
        return store(loaded);
    }

    /** Fügt einer Idee oder reservierten Reise einen möglichen Zeitraum hinzu (#17). */
    @Transactional
    public Trip addPeriod(UUID id, UUID optionId, LocalDate startDate, LocalDate endDate, boolean preferred) {
        Loaded loaded = loadWithPeriods(id);
        loaded.trip().addPeriodOption(optionId, startDate, endDate, preferred);
        return store(loaded);
    }

    /** Macht einen möglichen Zeitraum zum bevorzugten (oder nimmt die Markierung zurück) (#17). */
    @Transactional
    public Trip setPeriodPreferred(UUID id, UUID optionId, boolean preferred) {
        Loaded loaded = loadWithPeriods(id);
        requirePeriod(loaded.trip(), optionId);
        loaded.trip().setPeriodOptionPreferred(optionId, preferred);
        return store(loaded);
    }

    @Transactional
    public Trip removePeriod(UUID id, UUID optionId) {
        Loaded loaded = loadWithPeriods(id);
        requirePeriod(loaded.trip(), optionId);
        loaded.trip().removePeriodOption(optionId);
        return store(loaded);
    }

    @Transactional(readOnly = true)
    public Optional<Trip> findById(UUID id) {
        return trips.findById(id).map(trip -> {
            trip.attachPeriodOptions(periods.findByTripId(id));
            return trip;
        });
    }

    /** Alle Trips, an denen der Nutzer teilnimmt – neueste Reise zuerst. */
    @Transactional(readOnly = true)
    public List<Trip> findAllFor(UUID userId) {
        List<Trip> tripsOfUser = trips.findAllById(access.tripIdsOf(userId));
        Map<UUID, List<PeriodOption>> options =
                periods.findByTripIds(tripsOfUser.stream().map(Trip::getId).toList());
        for (Trip trip : tripsOfUser) {
            trip.attachPeriodOptions(options.getOrDefault(trip.getId(), List.of()));
        }
        return tripsOfUser.stream()
                .sorted(Comparator.comparing(Trip::getStartDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional
    public void delete(UUID id) {
        Trip trip = loadOrThrow(id);
        trip.delete();
        trips.deleteById(id);
        events.publishAll(trip.pullEvents());
    }

    /** Speichert das Aggregat und ersetzt seine Möglichkeiten, wenn das Aggregat sie geändert hat. */
    private Trip store(Loaded loaded) {
        Trip trip = loaded.trip();
        Trip saved = trips.save(trip);
        if (!loaded.options().equals(trip.getPeriodOptions())) {
            periods.replaceAll(trip.getId(), trip.getPeriodOptions());
        }
        saved.attachPeriodOptions(trip.getPeriodOptions());
        events.publishAll(trip.pullEvents());
        return saved;
    }

    private Loaded loadWithPeriods(UUID id) {
        Trip trip = loadOrThrow(id);
        List<PeriodOption> options = periods.findByTripId(id);
        trip.attachPeriodOptions(options);
        return new Loaded(trip, trip.getPeriodOptions());
    }

    private static void requirePeriod(Trip trip, UUID optionId) {
        if (trip.findPeriodOption(optionId).isEmpty()) {
            throw new PeriodOptionNotFoundException(trip.getId(), optionId);
        }
    }

    /** Summe über alle Module, die Unterkünfte bzw. Strecken einer Reise kennen. */
    private long countAccommodations(UUID tripId) {
        long sum = 0;
        for (TripBookingItems items : bookingItems) {
            sum += items.countAccommodations(tripId);
        }
        return sum;
    }

    private long countRoutes(UUID tripId) {
        long sum = 0;
        for (TripBookingItems items : bookingItems) {
            sum += items.countRoutes(tripId);
        }
        return sum;
    }

    private Trip loadOrThrow(UUID id) {
        return trips.findById(id)
                .orElseThrow(() -> new TripNotFoundException(id));
    }
}
