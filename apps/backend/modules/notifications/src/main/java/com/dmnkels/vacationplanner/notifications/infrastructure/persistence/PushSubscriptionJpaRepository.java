package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface PushSubscriptionJpaRepository extends JpaRepository<PushSubscriptionEntity, String> {

    List<PushSubscriptionEntity> findByUserIdOrderByCreatedAtAsc(UUID userId);

    @Modifying
    @Query("update PushSubscriptionEntity s set s.lastSuccessAt = :at where s.endpoint = :endpoint")
    int touchSuccess(@Param("endpoint") String endpoint, @Param("at") Instant at);

    /**
     * Löscht direkt in der Tabelle statt erst zu laden: zwei Läufe, die dasselbe verschwundene Gerät abmelden,
     * beißen sich nicht – der zweite trifft keine Zeile mehr, und das ist in Ordnung.
     */
    @Modifying
    @Query("delete from PushSubscriptionEntity s where s.endpoint = :endpoint")
    int deleteByEndpoint(@Param("endpoint") String endpoint);
}
