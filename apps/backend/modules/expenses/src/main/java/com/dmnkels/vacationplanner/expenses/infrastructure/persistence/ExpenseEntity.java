package com.dmnkels.vacationplanner.expenses.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "expenses", schema = "expenses")
public class ExpenseEntity {

    @Id
    private UUID id;
    private UUID tripId;
    private UUID payerId;
    private BigDecimal amount;
    private String description;
    private LocalDate date;
    /** Teilnehmer als kommaseparierte UUIDs (bewusst vereinfacht für M5). */
    private String participants;

    public ExpenseEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public UUID getPayerId() { return payerId; }
    public void setPayerId(UUID payerId) { this.payerId = payerId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getParticipants() { return participants; }
    public void setParticipants(String participants) { this.participants = participants; }
}
