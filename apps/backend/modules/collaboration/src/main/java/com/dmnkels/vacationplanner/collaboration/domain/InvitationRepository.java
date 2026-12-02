package com.dmnkels.vacationplanner.collaboration.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationRepository {
    void save(Invitation invitation);

    Optional<Invitation> findByToken(String token);

    void deleteByTripId(UUID tripId);

    /** Noch gültige Links der Reise, neueste zuerst (#79). */
    List<Invitation> findActiveByTripId(UUID tripId, Instant now);

    /** Löscht einen Link der Reise; false, wenn es ihn dort nicht gibt. */
    boolean delete(UUID tripId, String token);

    /** Löscht abgelaufene Links; liefert die Anzahl. */
    int deleteExpired(Instant now);
}
