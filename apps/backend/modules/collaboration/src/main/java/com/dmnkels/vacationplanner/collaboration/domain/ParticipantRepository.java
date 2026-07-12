package com.dmnkels.vacationplanner.collaboration.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParticipantRepository {

    Participant save(Participant participant);

    Optional<Participant> findByTripIdAndUserId(UUID tripId, UUID userId);

    List<Participant> findByTripId(UUID tripId);

    void deleteByTripIdAndUserId(UUID tripId, UUID userId);

    boolean existsByTripIdAndUserId(UUID tripId, UUID userId);
}
