package com.dmnkels.vacationplanner.savings.interfaces.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SavingsPlanResponse(
        UUID id,
        UUID tripId,
        UUID userId,
        BigDecimal targetAmount,
        LocalDate deadline,
        BigDecimal monthlyRate,
        String currency,
        BigDecimal savedAmount,
        BigDecimal remaining,
        double progress,
        boolean goalReached) {
}
