package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** PUT = vollständiges Ersetzen der Stammdaten; der Titel ist Pflicht. */
public record TripUpdateRequest(
        @NotBlank @Size(max = 255) String title,
        @Size(max = 255) String destination,
        LocalDate startDate,
        LocalDate endDate,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude,
        /**
         * Wird nicht mehr angenommen (#71): Zahlungsbedingungen stehen in den Kostenpositionen.
         * Ein gesetztes Feld – etwa von einem veralteten Frontend – antwortet mit 422, statt unbemerkt
         * verworfen zu werden. Als Object belassen, damit jedes „paymentTerms“ erkannt wird; null heißt nicht gesetzt.
         */
        Object paymentTerms,
        /** Optional: Version, auf der die Änderung beruht; weicht sie ab, antwortet der Server mit 409. */
        Long version,
        /**
         * true, wenn der Zeitraum einer gebuchten Reise bewusst geändert wird; ohne Bestätigung
         * lehnt der Server eine Zeitraum-Änderung mit 422 ab.
         */
        Boolean confirmPeriodChange) {

    public boolean periodChangeConfirmed() {
        return Boolean.TRUE.equals(confirmPeriodChange);
    }
}
