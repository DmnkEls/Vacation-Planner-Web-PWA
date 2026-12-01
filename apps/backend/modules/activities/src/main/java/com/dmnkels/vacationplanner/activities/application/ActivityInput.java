package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** Eine Aktivität, wie sie von außen kommt (Anlegen und Ersetzen). */
public record ActivityInput(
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
        BookingStatus bookingStatus,
        String link,
        String notes) {
}
