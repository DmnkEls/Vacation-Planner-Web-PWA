package com.dmnkels.vacationplanner.savings.application;

import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SavingsPlanServiceTest {

    @Mock
    SavingsPlanRepository plans;
    @Mock
    EventBus events;

    SavingsPlanService service;

    @BeforeEach
    void setUp() {
        // Tests rechnen mit LocalDate.now() – dieselbe Zone wie die Clock
        service = new SavingsPlanService(plans, events, Clock.systemDefaultZone());
    }

    @Test
    void createPersistsPlanAndPublishesEvent() {
        when(plans.findByTripIdAndUserId(any(), any())).thenReturn(Optional.empty());
        when(plans.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SavingsPlan plan = service.createOrUpdate(new CreateSavingsPlanCommand(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("1200.00"),
                LocalDate.now().plusMonths(12), "EUR"));

        verify(plans).save(any());
        verify(events).publishAll(any());
        assertThat(plan.getMonthlyRate()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(plan.getSavedAmount()).isEqualByComparingTo(BigDecimal.ZERO.setScale(2));
    }

    @Test
    void recordAddsAmountAndSignalsGoalReached() {
        UUID planId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SavingsPlan existing = SavingsPlan.rehydrate(planId, UUID.randomUUID(), userId,
                new BigDecimal("1000.00"), LocalDate.now().plusMonths(6),
                new BigDecimal("166.67"), "EUR", new BigDecimal("800.00"));
        when(plans.findById(planId)).thenReturn(Optional.of(existing));
        when(plans.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SavingsPlan after = service.record(new RecordSavingsCommand(planId, userId, new BigDecimal("250.00")));

        assertThat(after.getSavedAmount()).isEqualByComparingTo(new BigDecimal("1050.00"));
        assertThat(after.remaining()).isEqualByComparingTo(BigDecimal.ZERO.setScale(2));
        verify(events).publishAll(any());
    }

    @Test
    void recordRecalculatesMonthlyRate() {
        UUID planId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SavingsPlan existing = SavingsPlan.rehydrate(planId, UUID.randomUUID(), userId,
                new BigDecimal("1200.00"), LocalDate.now().plusMonths(12),
                new BigDecimal("100.00"), "EUR", BigDecimal.ZERO);
        when(plans.findById(planId)).thenReturn(Optional.of(existing));
        when(plans.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SavingsPlan after = service.record(new RecordSavingsCommand(planId, userId, new BigDecimal("600.00")));

        // 600 verbleibend auf 12 Monate verteilt
        assertThat(after.getMonthlyRate()).isEqualByComparingTo(new BigDecimal("50.00"));
    }

    @Test
    void deleteByTripRemovesPlans() {
        UUID tripId = UUID.randomUUID();

        service.deleteByTrip(tripId);

        verify(plans).deleteByTripId(tripId);
    }

    @Test
    void recordOnForeignPlanThrowsNotFound() {
        UUID planId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        SavingsPlan existing = SavingsPlan.rehydrate(planId, UUID.randomUUID(), owner,
                new BigDecimal("1000.00"), LocalDate.now().plusMonths(6),
                new BigDecimal("166.67"), "EUR", BigDecimal.ZERO);
        when(plans.findById(planId)).thenReturn(Optional.of(existing));

        try {
            service.record(new RecordSavingsCommand(planId, intruder, new BigDecimal("10.00")));
        } catch (SavingsPlanNotFoundException ex) {
            return;
        }
        throw new AssertionError("SavingsPlanNotFoundException erwartet");
    }
}
