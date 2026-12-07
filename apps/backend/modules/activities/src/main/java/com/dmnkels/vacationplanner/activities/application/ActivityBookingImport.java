package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;
import com.dmnkels.vacationplanner.common.domain.BookingImports;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

/** Tickets aus „Buchung importieren“ (#114, Etappe 3) – über den Port, den {@code integrations} kennt. */
@Component
public class ActivityBookingImport implements BookingImports.Activities {

    private final ActivityService service;

    public ActivityBookingImport(ActivityService service) {
        this.service = service;
    }

    @Override
    public UUID add(UUID tripId, BookingImports.ImportedActivity a) {
        String notes = a.bookingReference() == null ? a.notes() : a.notes() + " Buchungsnummer " + a.bookingReference() + ".";
        return service.add(tripId, new ActivityInput(a.date(), a.startTime(), a.title(), ActivityCategory.OTHER,
                a.placeName(), null, null, a.amount(), a.currency(), a.exchangeRate(), BookingStatus.BOOKED, null,
                notes)).id();
    }

    @Override
    public boolean has(UUID tripId, String title, LocalDate date) {
        String wanted = norm(title);
        return !wanted.isEmpty() && service.list(tripId).stream()
                .anyMatch(a -> date.equals(a.date()) && norm(a.title()).equals(wanted));
    }

    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }
}
