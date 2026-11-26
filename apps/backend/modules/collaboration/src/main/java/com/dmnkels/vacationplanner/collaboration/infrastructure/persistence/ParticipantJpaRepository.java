package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParticipantJpaRepository extends JpaRepository<ParticipantEntity, ParticipantId> {

    Optional<ParticipantEntity> findByTripIdAndUserId(UUID tripId, UUID userId);

    List<ParticipantEntity> findByTripId(UUID tripId);

    List<ParticipantEntity> findByUserId(UUID userId);

    void deleteByTripIdAndUserId(UUID tripId, UUID userId);

    void deleteByTripId(UUID tripId);

    boolean existsByTripIdAndUserId(UUID tripId, UUID userId);
}
