package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Ein angemeldetes Gerät im Schema {@code notifications} (Tabelle {@code push_subscriptions}, #28); der Endpunkt ist der Schlüssel. */
@Entity
@Table(name = "push_subscriptions", schema = "notifications")
public class PushSubscriptionEntity {

    @Id
    @Column(length = 2048)
    private String endpoint;

    private UUID userId;

    @Column(length = 255)
    private String p256dh;

    @Column(length = 64)
    private String auth;

    @Column(length = 255)
    private String userAgent;

    private Instant createdAt;

    private Instant lastSuccessAt;

    public PushSubscriptionEntity() {
    }

    public PushSubscriptionEntity(String endpoint, UUID userId, String p256dh, String auth, String userAgent,
                                  Instant createdAt, Instant lastSuccessAt) {
        this.endpoint = endpoint;
        this.userId = userId;
        this.p256dh = p256dh;
        this.auth = auth;
        this.userAgent = userAgent;
        this.createdAt = createdAt;
        this.lastSuccessAt = lastSuccessAt;
    }

    public String getEndpoint() { return endpoint; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getP256dh() { return p256dh; }
    public void setP256dh(String p256dh) { this.p256dh = p256dh; }
    public String getAuth() { return auth; }
    public void setAuth(String auth) { this.auth = auth; }
    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getLastSuccessAt() { return lastSuccessAt; }
    public void setLastSuccessAt(Instant lastSuccessAt) { this.lastSuccessAt = lastSuccessAt; }
}
