package com.dmnkels.vacationplanner.trips.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port für die Persistenz von {@link Trip}. Implementiert im Infrastruktur-Layer
 * (TripRepositoryImpl via Spring Data JPA). Domain kennt keine JPA.
 */
public interface TripRepository {

    Trip save(Trip trip);

    Optional<Trip> findById(UUID id);

    List<Trip> findAll();

    List<Trip> findAllById(Collection<UUID> ids);

    void deleteById(UUID id);

    boolean existsById(UUID id);
}
