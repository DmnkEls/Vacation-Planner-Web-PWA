package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.domain.TripCurrencies;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/** Stellt die Reiserwährung über den common-Port bereit (ADR-0002: andere Module kennen trips nicht). */
@Service
public class TripCurrencyProvider implements TripCurrencies {

    private final TripRepository trips;

    public TripCurrencyProvider(TripRepository trips) {
        this.trips = trips;
    }

    @Override
    public Optional<String> currencyOf(UUID tripId) {
        return trips.findById(tripId).map(t -> t.getCurrency());
    }
}
