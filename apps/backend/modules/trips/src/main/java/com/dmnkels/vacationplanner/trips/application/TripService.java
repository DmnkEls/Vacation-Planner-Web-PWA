package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Use-Case-Schicht für Trips. Lädt/mutiert das {@link Trip}-Aggregat, persistiert
 * es und veröffentlicht die dabei entstandenen Domain-Events über den EventBus.
 */
@Service
public class TripService {

    private final TripRepository trips;
    private final EventBus events;

    public TripService(TripRepository trips, EventBus events) {
        this.trips = trips;
        this.events = events;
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
        Trip saved = trips.save(trip);
        events.publishAll(saved.pullEvents());
        return saved;
    }

    @Transactional
    public Trip update(UUID id, UpdateTripCommand cmd) {
        Trip trip = loadOrThrow(id);
        trip.update(cmd.title(), cmd.destination(), cmd.startDate(), cmd.endDate());
        if (cmd.paymentTerms() != null) {
            trip.definePaymentTerms(cmd.paymentTerms());
        }
        Trip saved = trips.save(trip);
        events.publishAll(saved.pullEvents());
        return saved;
    }

    @Transactional
    public Trip publish(UUID id) {
        Trip trip = loadOrThrow(id);
        trip.publish();
        Trip saved = trips.save(trip);
        events.publishAll(saved.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<Trip> findById(UUID id) {
        return trips.findById(id);
    }

    @Transactional(readOnly = true)
    public List<Trip> findAll() {
        return trips.findAll();
    }

    @Transactional
    public void delete(UUID id) {
        trips.deleteById(id);
    }

    private Trip loadOrThrow(UUID id) {
        return trips.findById(id)
                .orElseThrow(() -> new TripNotFoundException(id));
    }

    /** Definieren von Zahlungsbedingung ist Teil der Trip-Mutation. */
    public PaymentTerms paymentTermsView(Trip trip) {
        return trip.getPaymentTerms();
    }
}
