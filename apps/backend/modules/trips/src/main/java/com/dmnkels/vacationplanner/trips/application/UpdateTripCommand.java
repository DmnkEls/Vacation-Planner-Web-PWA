package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;

import java.time.LocalDate;

public record UpdateTripCommand(
        String title,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        PaymentTerms paymentTerms,
        Double latitude,
        Double longitude,
        Long version) {

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             PaymentTerms paymentTerms) {
        this(title, destination, startDate, endDate, paymentTerms, null, null, null);
    }

    public UpdateTripCommand(String title, String destination, LocalDate startDate, LocalDate endDate,
                             PaymentTerms paymentTerms, Double latitude, Double longitude) {
        this(title, destination, startDate, endDate, paymentTerms, latitude, longitude, null);
    }
}
