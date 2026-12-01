package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

import java.util.UUID;

public interface TripJpaRepository extends JpaRepository<TripEntity, UUID> {

    /** Zeile der Reise exklusiv bis zum Transaktionsende (Sperre für parallele Änderungen, TripWriteLock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TripEntity t where t.id = :id")
    Optional<TripEntity> findByIdForUpdate(@Param("id") UUID id);
}
