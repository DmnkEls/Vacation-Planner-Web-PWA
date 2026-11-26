package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** Eine Einzahlung muss größer als 0 sein (0-Einzahlungen erzeugten bisher sinnlose Events). */
public record RecordSavingsRequest(@NotNull @Positive BigDecimal amount) {
}
