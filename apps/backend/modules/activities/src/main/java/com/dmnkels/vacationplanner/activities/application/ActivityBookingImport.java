package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;
import com.dmnkels.vacationplanner.common.domain.BookingImports;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Tickets aus „Buchung importieren“ (#114, Etappe 3) – über den Port, den {@code integrations} kennt. */
@Component
public class ActivityBookingImport implements BookingImports.Activities {

    private static final Pattern TOUR_WORD = Pattern.compile("(?i)\\b(tour|touren|führung|fuehrung|guided|excursion)\\b");

    private final ActivityService service;

    public ActivityBookingImport(ActivityService service) {
        this.service = service;
    }

    @Override
    public UUID add(UUID tripId, BookingImports.ImportedActivity a) {
        String notes = a.bookingReference() == null ? a.notes() : a.notes() + " Buchungsnummer " + a.bookingReference() + ".";
        return service.add(tripId, new ActivityInput(a.date(), a.startTime(), a.title(), categoryOf(a.title()),
                a.placeName(), null, null, a.amount(), a.currency(), a.exchangeRate(), BookingStatus.BOOKED, null,
                notes)).id();
    }

    @Override
    public boolean has(UUID tripId, String title, LocalDate date) {
        String wanted = norm(title);
        return !wanted.isEmpty() && service.list(tripId).stream()
                .anyMatch(a -> date.equals(a.date()) && norm(a.title()).equals(wanted));
    }

    /** Touren und Führungen bekommen die Kategorie Tour; alles andere bleibt Sonstiges. */
    static ActivityCategory categoryOf(String title) {
        return title != null && TOUR_WORD.matcher(title).find() ? ActivityCategory.TOUR : ActivityCategory.OTHER;
    }

    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }
}
