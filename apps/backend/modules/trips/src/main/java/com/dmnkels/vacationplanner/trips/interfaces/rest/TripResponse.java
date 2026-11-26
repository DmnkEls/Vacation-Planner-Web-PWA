package com.dmnkels.vacationplanner.trips.interfaces.rest;

import java.time.LocalDate;
import java.util.UUID;

public record TripResponse(
        UUID id,
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        Double latitude,
        Double longitude,
        String status,
        String currency,
        UUID organizerId,
        PaymentTermsDto paymentTerms,
        Long version) {
}
