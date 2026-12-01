package com.dmnkels.vacationplanner.notifications.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Ein Eintrag im Benachrichtigungskanal einer Reise im Schema {@code notifications}; {@code eventId} macht ihn genau-once. */
@Entity
@Table(name = "notifications", schema = "notifications")
public class NotificationEntity {
    @Id
    private UUID id;
    private UUID eventId;
    private UUID tripId;
    private String type;
    private String title;
    private String body;
    private LocalDate dueOn;
    private BigDecimal amount;
    private String currency;
    private Instant createdAt;

    public NotificationEntity() {
    }

    public NotificationEntity(UUID id, UUID eventId, UUID tripId, String type, String title, String body,
                              LocalDate dueOn, BigDecimal amount, String currency, Instant createdAt) {
        this.id = id;
        this.eventId = eventId;
        this.tripId = tripId;
        this.type = type;
        this.title = title;
        this.body = body;
        this.dueOn = dueOn;
        this.amount = amount;
        this.currency = currency;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate dueOn) { this.dueOn = dueOn; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
