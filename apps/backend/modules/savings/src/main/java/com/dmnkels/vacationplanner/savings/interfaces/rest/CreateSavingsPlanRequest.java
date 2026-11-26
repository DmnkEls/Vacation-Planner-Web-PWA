package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateSavingsPlanRequest(
        @NotNull @Positive BigDecimal targetAmount,
        @NotNull LocalDate deadline,
        @Pattern(regexp = "[A-Z]{3}", message = "ISO-4217-Code, z. B. EUR") String currency) {
}
