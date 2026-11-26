package com.dmnkels.vacationplanner.savings.domain;

import com.dmnkels.vacationplanner.common.domain.AggregateRoot;
import com.dmnkels.vacationplanner.savings.domain.event.SavingsPlanCreated;
import com.dmnkels.vacationplanner.savings.domain.event.SavingsRecorded;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Sparplan eines Teilnehmers für einen Trip. Ziel: bis zur Deadline den Zielbetrag
 * erreicht haben. {@code monthlyRate} wird bei Erstellung aus Zielbetrag und
 * verbleibenden Monaten berechnet (SavingsPlanCalculator).
 */
public class SavingsPlan extends AggregateRoot {

    private final UUID id;
    private final UUID tripId;
    private final UUID userId;
    private final BigDecimal targetAmount;
    private final LocalDate deadline;
    private BigDecimal monthlyRate;
    private final String currency;
    private BigDecimal savedAmount;

    private SavingsPlan(UUID id, UUID tripId, UUID userId, BigDecimal targetAmount,
                        LocalDate deadline, BigDecimal monthlyRate, String currency,
                        BigDecimal savedAmount) {
        this.id = Objects.requireNonNull(id);
        this.tripId = Objects.requireNonNull(tripId);
        this.userId = Objects.requireNonNull(userId);
        this.targetAmount = Objects.requireNonNull(targetAmount);
        this.deadline = Objects.requireNonNull(deadline);
        this.monthlyRate = Objects.requireNonNull(monthlyRate);
        this.currency = currency == null ? "EUR" : currency;
        this.savedAmount = savedAmount == null ? BigDecimal.ZERO : savedAmount;
    }

    public static SavingsPlan create(UUID id, UUID tripId, UUID userId, BigDecimal targetAmount,
                                     LocalDate deadline, BigDecimal monthlyRate, String currency) {
        SavingsPlan plan = new SavingsPlan(id, tripId, userId, targetAmount, deadline,
                monthlyRate, currency, BigDecimal.ZERO);
        plan.registerEvent(new SavingsPlanCreated(id, UUID.randomUUID(), Instant.now(), tripId, userId, targetAmount));
        return plan;
    }

    public static SavingsPlan rehydrate(UUID id, UUID tripId, UUID userId, BigDecimal targetAmount,
                                        LocalDate deadline, BigDecimal monthlyRate, String currency,
                                        BigDecimal savedAmount) {
        return new SavingsPlan(id, tripId, userId, targetAmount, deadline, monthlyRate, currency, savedAmount);
    }

    /** Trägt einen getätigten Sparbetrag ein und liefert true, falls das Ziel damit erreicht wurde. */
    public boolean recordSavings(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Sparbetrag muss ≥ 0 sein.");
        }
        this.savedAmount = this.savedAmount.add(amount);
        boolean reached = this.savedAmount.compareTo(targetAmount) >= 0;
        registerEvent(new SavingsRecorded(id, UUID.randomUUID(), Instant.now(), amount, savedAmount, reached));
        return reached;
    }

    /**
     * Berechnet die Monatsrate aus dem Restbetrag und den verbleibenden Monaten neu
     * (nach Einzahlungen oder zu Monatsbeginn).
     */
    public void recalculateRate(LocalDate today) {
        this.monthlyRate = SavingsPlanCalculator.recalculate(targetAmount, savedAmount, deadline, today);
    }

    /** Noch zu sparender Betrag (≥ 0). */
    public BigDecimal remaining() {
        BigDecimal r = targetAmount.subtract(savedAmount);
        return r.signum() < 0 ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : r;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public UUID getUserId() { return userId; }
    public BigDecimal getTargetAmount() { return targetAmount; }
    public LocalDate getDeadline() { return deadline; }
    public BigDecimal getMonthlyRate() { return monthlyRate; }
    public String getCurrency() { return currency; }
    public BigDecimal getSavedAmount() { return savedAmount; }

    @Override
    public String toString() {
        return "SavingsPlan{id=" + id + ", tripId=" + tripId + ", target=" + targetAmount
                + ", saved=" + savedAmount + ", monthlyRate=" + monthlyRate + '}';
    }
}
