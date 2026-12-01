package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DeadlineDoneJpaRepository extends JpaRepository<DeadlineDoneEntity, DeadlineDoneKey> {
    List<DeadlineDoneEntity> findByTripId(UUID tripId);

    Optional<DeadlineDoneEntity> findByTripIdAndKindAndReferenceId(UUID tripId, String kind, UUID referenceId);

    void deleteByTripId(UUID tripId);
}
