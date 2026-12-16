package com.dmnkels.vacationplanner.packing.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PackingShareLinkRepository {

    void save(PackingShareLink link, String tokenHash);

    /** Reise zu einem aktiven (nicht widerrufenen) Link-Hash. */
    Optional<UUID> findActiveTripIdByTokenHash(String tokenHash);

    List<PackingShareLink> findActiveByTripId(UUID tripId);

    /** Widerruft einen aktiven Link der Reise. Liefert false, wenn es keinen solchen Link gibt. */
    boolean revoke(UUID tripId, UUID linkId, java.time.Instant at);

    void deleteByTripId(UUID tripId);
}
