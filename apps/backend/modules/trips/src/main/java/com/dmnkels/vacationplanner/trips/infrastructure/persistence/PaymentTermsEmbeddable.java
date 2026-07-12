package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.time.LocalDate;

@Embeddable
public class PaymentTermsEmbeddable {

    private BigDecimal depositAmount;
    private BigDecimal depositPercent;
    private LocalDate depositDueDate;
    private BigDecimal balanceAmount;
    private LocalDate balanceDueDate;

    public PaymentTermsEmbeddable() {
    }

    public PaymentTermsEmbeddable(BigDecimal depositAmount, BigDecimal depositPercent, LocalDate depositDueDate,
                                  BigDecimal balanceAmount, LocalDate balanceDueDate) {
        this.depositAmount = depositAmount;
        this.depositPercent = depositPercent;
        this.depositDueDate = depositDueDate;
        this.balanceAmount = balanceAmount;
        this.balanceDueDate = balanceDueDate;
    }

    public BigDecimal getDepositAmount() { return depositAmount; }
    public void setDepositAmount(BigDecimal depositAmount) { this.depositAmount = depositAmount; }

    public BigDecimal getDepositPercent() { return depositPercent; }
    public void setDepositPercent(BigDecimal depositPercent) { this.depositPercent = depositPercent; }

    public LocalDate getDepositDueDate() { return depositDueDate; }
    public void setDepositDueDate(LocalDate depositDueDate) { this.depositDueDate = depositDueDate; }

    public BigDecimal getBalanceAmount() { return balanceAmount; }
    public void setBalanceAmount(BigDecimal balanceAmount) { this.balanceAmount = balanceAmount; }

    public LocalDate getBalanceDueDate() { return balanceDueDate; }
    public void setBalanceDueDate(LocalDate balanceDueDate) { this.balanceDueDate = balanceDueDate; }
}
