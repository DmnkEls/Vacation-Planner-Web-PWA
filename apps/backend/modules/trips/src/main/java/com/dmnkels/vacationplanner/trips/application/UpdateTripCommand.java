package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;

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
        PaymentTerms paymentTerms,
        Double latitude,
        Double longitude,
        Long version,
        boolean confirmPeriodChange) {

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             PaymentTerms paymentTerms) {
        this(title, destination, startDate, endDate, paymentTerms, null, null, null, false);
    }

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             PaymentTerms paymentTerms, Double latitude, Double longitude) {
        this(title, destination, startDate, endDate, paymentTerms, latitude, longitude, null, false);
    }

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             PaymentTerms paymentTerms, Double latitude, Double longitude, Long version) {
        this(title, destination, startDate, endDate, paymentTerms, latitude, longitude, version, false);
    }
}
