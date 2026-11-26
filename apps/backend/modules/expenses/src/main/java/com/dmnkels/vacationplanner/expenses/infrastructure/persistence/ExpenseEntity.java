package com.dmnkels.vacationplanner.expenses.infrastructure.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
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

    /** Beteiligte als eigene Tabelle (statt CSV-Spalte), damit sie abfragbar und konsistent sind. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "expense_participants", schema = "expenses",
            joinColumns = @JoinColumn(name = "expense_id"))
    @Column(name = "user_id", nullable = false)
    @Fetch(FetchMode.SUBSELECT)
    private Set<UUID> participants = new LinkedHashSet<>();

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

    public Set<UUID> getParticipants() { return participants; }
    public void setParticipants(Set<UUID> participants) { this.participants = participants; }
}
