package com.dmnkels.vacationplanner.trips.interfaces.rest;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record TripUpdateRequest(
        @Size(max = 255) String title,
        @Size(max = 255) String destination,
        LocalDate startDate,
        LocalDate endDate,
        PaymentTermsDto paymentTerms) {
}
