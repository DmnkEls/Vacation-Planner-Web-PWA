package com.dmnkels.vacationplanner.notifications.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Speicher der Geräte-Anmeldungen für Web Push (#28); ein Endpunkt, ein Nutzer. */
public interface PushSubscriptionRepository {

    void save(PushSubscription subscription);

    Optional<PushSubscription> findByEndpoint(String endpoint);

    List<PushSubscription> findByUserId(UUID userId);

    void deleteByEndpoint(String endpoint);

    void touchSuccess(String endpoint, Instant at);
}
