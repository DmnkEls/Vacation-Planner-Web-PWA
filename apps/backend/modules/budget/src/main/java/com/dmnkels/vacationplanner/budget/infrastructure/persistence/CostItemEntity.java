package com.dmnkels.vacationplanner.budget.infrastructure.persistence;
import com.dmnkels.vacationplanner.common.domain.SplitMode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import com.dmnkels.vacationplanner.budget.domain.CostCategory;
import com.dmnkels.vacationplanner.budget.domain.ReferenceType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Kostenposition im Schema {@code budget}: Betrag in erfasster Währung mit Kurs, Zahlungen liegen in separater Tabelle. */
@Entity
@Table(name = "cost_items", schema = "budget")
public class CostItemEntity {
    @Id
    private UUID id;
    private UUID tripId;
    private int position;
    @Enumerated(EnumType.STRING)
    private CostCategory category;
    private String title;
    @Enumerated(EnumType.STRING)
    private ReferenceType referenceType;
    private UUID referenceId;
    private String currency;
    private BigDecimal exchangeRate;
    private BigDecimal estimate;
    private BigDecimal actual;
    private UUID bookedBy;
    private Instant createdAt;
    /** Verteilung auf die Teilnehmer (#27); die Anteile liegen in {@code cost_item_shares}. */
    @Enumerated(EnumType.STRING)
    private SplitMode splitMode;

    public CostItemEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }

    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }

    public CostCategory getCategory() { return category; }
    public void setCategory(CostCategory category) { this.category = category; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public ReferenceType getReferenceType() { return referenceType; }
    public void setReferenceType(ReferenceType referenceType) { this.referenceType = referenceType; }

    public UUID getReferenceId() { return referenceId; }
    public void setReferenceId(UUID referenceId) { this.referenceId = referenceId; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public BigDecimal getExchangeRate() { return exchangeRate; }
    public void setExchangeRate(BigDecimal exchangeRate) { this.exchangeRate = exchangeRate; }

    public BigDecimal getEstimate() { return estimate; }
    public void setEstimate(BigDecimal estimate) { this.estimate = estimate; }

    public BigDecimal getActual() { return actual; }
    public void setActual(BigDecimal actual) { this.actual = actual; }

    public UUID getBookedBy() { return bookedBy; }
    public void setBookedBy(UUID bookedBy) { this.bookedBy = bookedBy; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public SplitMode getSplitMode() { return splitMode; }
    public void setSplitMode(SplitMode splitMode) { this.splitMode = splitMode; }
}
