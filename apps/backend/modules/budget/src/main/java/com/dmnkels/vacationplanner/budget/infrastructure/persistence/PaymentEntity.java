package com.dmnkels.vacationplanner.budget.infrastructure.persistence;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Zahlung an einer Kostenposition im Schema {@code budget}; fällt mit der Position weg (ON DELETE CASCADE). */
@Entity
@Table(name = "payments", schema = "budget")
public class PaymentEntity {
    @Id
    private UUID id;
    private UUID costItemId;
    private LocalDate date;
    private BigDecimal amount;
    private LocalDate paidOn;
    private UUID paidBy;

    public PaymentEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getCostItemId() { return costItemId; }
    public void setCostItemId(UUID costItemId) { this.costItemId = costItemId; }

    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getPaidOn() { return paidOn; }
    public void setPaidOn(LocalDate paidOn) { this.paidOn = paidOn; }

    public UUID getPaidBy() { return paidBy; }
    public void setPaidBy(UUID paidBy) { this.paidBy = paidBy; }
}
