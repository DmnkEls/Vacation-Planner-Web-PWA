package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request zum Anlegen eines Trips. Der Organisator wird NICHT im Body gesetzt,
 * sondern aus dem authentifizierten JWT (Keycloak 'sub') bezogen – siehe TripController.
 */
public record TripCreateRequest(
        @NotBlank @Size(max = 255) String title,
        @Size(max = 255) String destination,
        LocalDate startDate,
        LocalDate endDate,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Pattern(regexp = "[A-Z]{3}", message = "ISO-4217-Code, z. B. EUR") String currency) {
}
