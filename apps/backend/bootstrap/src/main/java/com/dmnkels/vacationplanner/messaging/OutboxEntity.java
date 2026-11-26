package com.dmnkels.vacationplanner.messaging;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events", schema = "messaging")
public class OutboxEntity {

    @Id
    private UUID id;
    private String type;
    private UUID aggregateId;
    private String payload;
    private Instant occurredAt;
    private Instant createdAt;
    private boolean published;
    private Instant publishedAt;
    private int attempts;
    private Instant nextAttemptAt;
    private String lastError;
    /** „Dead Letter": nach zu vielen Fehlversuchen aufgegeben, wartet auf manuelle Prüfung. */
    private boolean dead;

    public OutboxEntity() {
    }

    public OutboxEntity(UUID id, String type, UUID aggregateId, String payload, Instant occurredAt) {
        this.id = id;
        this.type = type;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.occurredAt = occurredAt;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
        this.published = false;
        this.attempts = 0;
        this.dead = false;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public UUID getAggregateId() { return aggregateId; }
    public void setAggregateId(UUID aggregateId) { this.aggregateId = aggregateId; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public boolean isPublished() { return published; }
    public void setPublished(boolean published) { this.published = published; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(Instant nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public boolean isDead() { return dead; }
    public void setDead(boolean dead) { this.dead = dead; }
}
