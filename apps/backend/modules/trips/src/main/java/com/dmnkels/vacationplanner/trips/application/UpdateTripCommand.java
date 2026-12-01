package com.dmnkels.vacationplanner.trips.application;

import java.time.LocalDate;

/**
 * PUT = vollständiges Ersetzen der Stammdaten.
 *
 * @param confirmPeriodChange  true, wenn der Zeitraum einer gebuchten Reise bewusst geändert wird
 */
public record UpdateTripCommand(
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        Double latitude,
        Double longitude,
        Long version,
        boolean confirmPeriodChange) {

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate) {
        this(title, destination, startDate, endDate, null, null, null, false);
    }

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             Double latitude, Double longitude) {
        this(title, destination, startDate, endDate, latitude, longitude, null, false);
    }

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             Double latitude, Double longitude, Long version) {
        this(title, destination, startDate, endDate, latitude, longitude, version, false);
    }
}
