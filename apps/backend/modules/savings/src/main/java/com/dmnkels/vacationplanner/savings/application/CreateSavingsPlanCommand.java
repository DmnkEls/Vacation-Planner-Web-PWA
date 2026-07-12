package com.dmnkels.vacationplanner.savings.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateSavingsPlanCommand(
        UUID tripId,
        UUID userId,
        BigDecimal targetAmount,
        LocalDate deadline,
        String currency) {
}
