package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.domain.Activity;
import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.ActivityCost;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Eine Aktivität. Kosten stehen in der erfassten Währung und, mit dem erfassten Kurs umgerechnet,
 * in der Reiserwährung ({@code amountInTripCurrency}).
 */
public record ActivityResponse(
        UUID id,
        UUID tripId,
        LocalDate date,
        LocalTime startTime,
        String title,
        ActivityCategory category,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal amount,
        String currency,
        BigDecimal exchangeRate,
        String tripCurrency,
        BigDecimal amountInTripCurrency,
        BookingStatus bookingStatus,
        String link,
        String notes,
        int position,
        Instant createdAt,
        TourBody tour) {

    public static ActivityResponse of(Activity a, String tripCurrency) {
        return of(a, tripCurrency, null);
    }

    public static ActivityResponse of(Activity a, String tripCurrency, TourBody tour) {
        ActivityCost cost = a.cost();
        return new ActivityResponse(a.id(), a.tripId(), a.date(), a.startTime(), a.title(), a.category(),
                a.placeName(), a.latitude(), a.longitude(),
                cost == null ? null : cost.amount(),
                cost == null ? null : cost.currency(),
                cost == null ? null : cost.exchangeRate(),
                tripCurrency,
                cost == null ? null : cost.inTripCurrencyAmount(),
                a.bookingStatus(), a.link(), a.notes(), a.position(), a.createdAt(), tour);
    }
}
