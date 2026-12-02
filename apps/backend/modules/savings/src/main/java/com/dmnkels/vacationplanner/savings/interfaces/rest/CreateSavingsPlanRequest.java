package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateSavingsPlanRequest(
        @NotNull @Positive @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.") BigDecimal targetAmount,
        @NotNull LocalDate deadline,
        @Pattern(regexp = "[A-Z]{3}", message = "ISO-4217-Code, z. B. EUR") String currency) {
}
