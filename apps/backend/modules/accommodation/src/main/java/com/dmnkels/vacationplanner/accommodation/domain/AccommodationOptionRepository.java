package com.dmnkels.vacationplanner.accommodation.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccommodationOptionRepository {

    AccommodationOption save(AccommodationOption option);

    Optional<AccommodationOption> findById(UUID id);

    /** Alle Optionen der Reise in ihrer Reihenfolge (Position, dann Anlegezeitpunkt). */
    List<AccommodationOption> findByTripId(UUID tripId);

    long countByTripId(UUID tripId);

    long countBookedByTripId(UUID tripId);

    void deleteById(UUID id);

    void deleteByTripId(UUID tripId);
}
