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

    /**
     * Sperrt die Zeile der Reise bis zum Ende der laufenden Transaktion – für Änderungen aus anderen
     * Modulen, die nacheinander laufen müssen (siehe {@code TripWriteLock} in common). Eine unbekannte
     * Reise sperrt nichts.
     */
    void lockById(UUID id);

    List<Trip> findAll();

    List<Trip> findAllById(Collection<UUID> ids);

    void deleteById(UUID id);

    boolean existsById(UUID id);
}
