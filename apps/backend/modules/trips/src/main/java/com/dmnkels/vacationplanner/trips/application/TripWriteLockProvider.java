package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.domain.TripWriteLock;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Stellt die Schreibsperre je Reise über den common-Port bereit (ADR-0002: andere Module kennen trips nicht). */
@Service
public class TripWriteLockProvider implements TripWriteLock {

    private final TripRepository trips;

    public TripWriteLockProvider(TripRepository trips) {
        this.trips = trips;
    }

    @Override
    public void acquire(UUID tripId) {
        trips.lockById(tripId);
    }
}
