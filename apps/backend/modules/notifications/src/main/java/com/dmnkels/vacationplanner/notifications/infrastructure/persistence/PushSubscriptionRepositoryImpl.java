package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import com.dmnkels.vacationplanner.notifications.domain.PushSubscription;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscriptionRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional
public class PushSubscriptionRepositoryImpl implements PushSubscriptionRepository {

    private final PushSubscriptionJpaRepository jpa;

    public PushSubscriptionRepositoryImpl(PushSubscriptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void save(PushSubscription subscription) {
        // Ein bekannter Endpunkt gehört ab jetzt dem, der ihn neu anmeldet (gleicher Browser, neuer Login).
        PushSubscriptionEntity entity = jpa.findById(subscription.endpoint()).orElseGet(() -> new PushSubscriptionEntity(
                subscription.endpoint(), subscription.userId(), subscription.p256dh(), subscription.auth(),
                subscription.userAgent(), subscription.createdAt() == null ? Instant.now() : subscription.createdAt(),
                subscription.lastSuccessAt()));
        entity.setUserId(subscription.userId());
        entity.setP256dh(subscription.p256dh());
        entity.setAuth(subscription.auth());
        if (subscription.userAgent() != null) {
            entity.setUserAgent(subscription.userAgent());
        }
        jpa.save(entity);
    }

    @Override
    public Optional<PushSubscription> findByEndpoint(String endpoint) {
        return jpa.findById(endpoint).map(PushSubscriptionRepositoryImpl::toDomain);
    }

    @Override
    public List<PushSubscription> findByUserId(UUID userId) {
        return jpa.findByUserIdOrderByCreatedAtAsc(userId).stream().map(PushSubscriptionRepositoryImpl::toDomain).toList();
    }

    @Override
    public void deleteByEndpoint(String endpoint) {
        jpa.deleteByEndpoint(endpoint);
    }

    @Override
    public void touchSuccess(String endpoint, Instant at) {
        jpa.touchSuccess(endpoint, at);
    }

    static PushSubscription toDomain(PushSubscriptionEntity e) {
        return new PushSubscription(e.getUserId(), e.getEndpoint(), e.getP256dh(), e.getAuth(), e.getUserAgent(),
                e.getCreatedAt(), e.getLastSuccessAt());
    }
}
