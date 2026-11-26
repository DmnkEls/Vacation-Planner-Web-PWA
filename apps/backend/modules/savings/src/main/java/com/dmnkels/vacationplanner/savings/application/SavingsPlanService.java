package com.dmnkels.vacationplanner.savings.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlanCalculator;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class SavingsPlanService {

    private final SavingsPlanRepository plans;
    private final EventBus events;

    public SavingsPlanService(SavingsPlanRepository plans, EventBus events) {
        this.plans = plans;
        this.events = events;
    }

    @Transactional
    public SavingsPlan createOrUpdate(CreateSavingsPlanCommand cmd) {
        LocalDate today = LocalDate.now();
        SavingsPlan plan = plans.findByTripIdAndUserId(cmd.tripId(), cmd.userId())
                .map(existing -> SavingsPlan.rehydrate(
                        existing.getId(), existing.getTripId(), existing.getUserId(),
                        cmd.targetAmount(), cmd.deadline(),
                        // schon Gespartes mindert die Rate
                        SavingsPlanCalculator.recalculate(
                                cmd.targetAmount(), existing.getSavedAmount(), cmd.deadline(), today),
                        existing.getCurrency(), existing.getSavedAmount()))
                .orElseGet(() -> SavingsPlan.create(
                        UUID.randomUUID(), cmd.tripId(), cmd.userId(), cmd.targetAmount(),
                        cmd.deadline(), SavingsPlanCalculator.monthlyRateFor(cmd.targetAmount(), cmd.deadline(), today),
                        cmd.currency()));
        SavingsPlan saved = plans.save(plan);
        events.publishAll(plan.pullEvents());
        return saved;
    }

    @Transactional
    public SavingsPlan record(RecordSavingsCommand cmd) {
        SavingsPlan plan = plans.findById(cmd.planId())
                .orElseThrow(() -> new SavingsPlanNotFoundException(cmd.planId()));
        if (!plan.getUserId().equals(cmd.userId())) {
            throw new SavingsPlanNotFoundException(cmd.planId()); // kein Leak über Fremd-IDs
        }
        plan.recordSavings(cmd.amount());
        plan.recalculateRate(LocalDate.now());
        SavingsPlan saved = plans.save(plan);
        events.publishAll(plan.pullEvents());
        return saved;
    }

    /** Räumt alle Pläne eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        plans.deleteByTripId(tripId);
    }

    @Transactional(readOnly = true)
    public Optional<SavingsPlan> findByTripAndUser(UUID tripId, UUID userId) {
        return plans.findByTripIdAndUserId(tripId, userId);
    }

    @Transactional(readOnly = true)
    public List<SavingsPlan> findByTrip(UUID tripId) {
        return plans.findByTripId(tripId);
    }
}
