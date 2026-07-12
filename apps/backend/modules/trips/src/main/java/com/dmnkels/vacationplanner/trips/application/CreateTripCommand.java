package com.dmnkels.vacationplanner.trips.application;

import java.time.LocalDate;
import java.util.UUID;

public record CreateTripCommand(
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        String currency,
        UUID organizerId) {
}
