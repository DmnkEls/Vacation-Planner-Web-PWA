package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record RecordSavingsRequest(@NotNull @PositiveOrZero BigDecimal amount) {
}
