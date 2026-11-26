package com.dmnkels.vacationplanner.collaboration.domain;

import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository {
    void save(Invitation invitation);

    Optional<Invitation> findByToken(String token);

    void deleteByTripId(UUID tripId);
}
