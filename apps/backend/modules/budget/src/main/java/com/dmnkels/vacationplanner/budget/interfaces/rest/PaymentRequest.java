package com.dmnkels.vacationplanner.budget.interfaces.rest;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Zahlung an einer Kostenposition (An- oder Restzahlung).
 *
 * @param id     Id einer bereits erfassten Zahlung – sie behält ihren Stand; leer = neue Zahlung
 * @param date   Fälligkeit der Zahlung
 * @param amount Betrag in der Währung der Position
 * @param paidOn Tag, an dem gezahlt wurde; leer = noch offen
 * @param paidBy Nutzer-ID, die gezahlt hat; gehört zusammen mit {@code paidOn}
 */
public record PaymentRequest(
        UUID id,

        @NotNull(message = "Eine Zahlung braucht ein Datum.")
        LocalDate date,

        @NotNull(message = "Der Betrag einer Zahlung muss größer als 0 sein.")
        @DecimalMin(value = "0", inclusive = false, message = "Der Betrag einer Zahlung muss größer als 0 sein.")
        @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.")
        BigDecimal amount,

        LocalDate paidOn,

        UUID paidBy) {
}
