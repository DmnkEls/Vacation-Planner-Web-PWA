package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Use-Case-Schicht für Trips. Lädt/mutiert das {@link Trip}-Aggregat, persistiert
 * es und veröffentlicht die dabei entstandenen Domain-Events über den EventBus.
 *
 * <p>Die Berechtigungsprüfung (wer darf was) passiert vor dem Aufruf im Controller über
 * {@link TripAccess}; der Owner wird hier synchron in derselben Transaktion angelegt
 * (ADR-0008), damit der Trip nie ohne Besitzer existiert.
 */
@Service
public class TripService {

    private final TripRepository trips;
    private final EventBus events;
    private final TripAccess access;

    public TripService(TripRepository trips, EventBus events, TripAccess access) {
        this.trips = trips;
        this.events = events;
        this.access = access;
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
        access.grantOwner(saved.getId(), cmd.organizerId());
        events.publishAll(trip.pullEvents());
        return saved;
    }

    @Transactional
    public Trip update(UUID id, UpdateTripCommand cmd) {
        Trip trip = loadOrThrow(id);
        if (cmd.version() != null && !cmd.version().equals(trip.getVersion())) {
            // Jemand anderes hat den Trip inzwischen geändert – nicht stillschweigend überschreiben
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(Trip.class, id);
        }
        trip.update(cmd.title(), cmd.destination(), cmd.startDate(), cmd.endDate());
        trip.locate(cmd.latitude(), cmd.longitude());
        if (cmd.paymentTerms() != null) {
            trip.definePaymentTerms(cmd.paymentTerms());
        }
        Trip saved = trips.save(trip);
        events.publishAll(trip.pullEvents());
        return saved;
    }

    @Transactional
    public Trip publish(UUID id) {
        Trip trip = loadOrThrow(id);
        trip.publish();
        Trip saved = trips.save(trip);
        events.publishAll(trip.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<Trip> findById(UUID id) {
        return trips.findById(id);
    }

    /** Alle Trips, an denen der Nutzer teilnimmt – neueste Reise zuerst. */
    @Transactional(readOnly = true)
    public List<Trip> findAllFor(UUID userId) {
        return trips.findAllById(access.tripIdsOf(userId)).stream()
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

    private Trip loadOrThrow(UUID id) {
        return trips.findById(id)
                .orElseThrow(() -> new TripNotFoundException(id));
    }
}
