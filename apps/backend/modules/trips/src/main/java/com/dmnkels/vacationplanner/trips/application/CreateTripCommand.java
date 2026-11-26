package com.dmnkels.vacationplanner.trips.application;

import java.time.LocalDate;
import java.util.UUID;

public record CreateTripCommand(
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        String currency,
        UUID organizerId,
        Double latitude,
        Double longitude) {

    public CreateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             String currency, UUID organizerId) {
        this(title, destination, startDate, endDate, currency, organizerId, null, null);
    }
}
