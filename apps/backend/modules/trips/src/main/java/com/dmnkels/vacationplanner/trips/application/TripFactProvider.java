package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import org.springframework.stereotype.Service;

import java.util.List;

import java.util.Optional;
import java.util.UUID;

/** Stellt die Eckdaten einer Reise über den common-Port bereit (ADR-0002: andere Module kennen trips nicht). */
@Service
public class TripFactProvider implements TripFacts {

    private final TripRepository trips;

    public TripFactProvider(TripRepository trips) {
        this.trips = trips;
    }

    @Override
    public Optional<TripFact> factOf(UUID tripId) {
        return trips.findById(tripId)
                .map(t -> new TripFact(t.getCurrency(), t.getStartDate(), t.getEndDate()));
    }

    @Override
    public List<UUID> allTripIds() {
        return trips.findAll().stream().map(Trip::getId).toList();
    }
}
