package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.trips.domain.TripStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TripResponse(
        UUID id,
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        Double latitude,
        Double longitude,
        TripStatus status,
        String currency,
        UUID organizerId,
        PaymentTermsDto paymentTerms,
        Long version,
        /** Mögliche Zeiträume (#17); leer ab Status PLANNED. */
        List<TripPeriodOptionResponse> periods) {
}
