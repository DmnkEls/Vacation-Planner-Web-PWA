package com.dmnkels.vacationplanner.savings.interfaces.rest;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** Eine Einzahlung muss größer als 0 sein (0-Einzahlungen erzeugten bisher sinnlose Events). */
public record RecordSavingsRequest(@NotNull @Positive @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.") BigDecimal amount) {
}
