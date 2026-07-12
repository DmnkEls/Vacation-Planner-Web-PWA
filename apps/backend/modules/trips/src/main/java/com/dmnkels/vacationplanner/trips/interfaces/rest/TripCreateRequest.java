package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.NotBlank;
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
        String currency) {
}
