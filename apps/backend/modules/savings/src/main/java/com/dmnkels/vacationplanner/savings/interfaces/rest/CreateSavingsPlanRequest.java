package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateSavingsPlanRequest(
        @NotNull @Positive BigDecimal targetAmount,
        @NotNull LocalDate deadline,
        String currency) {
}
