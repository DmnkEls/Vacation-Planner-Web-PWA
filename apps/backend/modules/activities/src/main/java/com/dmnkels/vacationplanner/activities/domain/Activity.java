package com.dmnkels.vacationplanner.activities.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Eine Aktivität oder ein Ausflug an einem Reisetag (#23). Ohne Uhrzeit ist sie eine Idee, die
 * unter den Tagesprogrammen steht; die Reihenfolge innerhalb eines Tags hält {@code position}.
 */
public record Activity(
        UUID id,
        UUID tripId,
        LocalDate date,
        LocalTime startTime,
        String title,
        ActivityCategory category,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        ActivityCost cost,
        BookingStatus bookingStatus,
        String link,
        String notes,
        int position,
        Instant createdAt) {

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LNG = new BigDecimal("-180");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public Activity {
        if (date == null) {
            throw new IllegalArgumentException("Das Datum der Aktivität fehlt.");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Der Titel der Aktivität fehlt.");
        }
        title = title.trim();
        if (latitude != null && (latitude.compareTo(MIN_LAT) < 0 || latitude.compareTo(MAX_LAT) > 0)) {
            throw new IllegalArgumentException("Der Breitengrad muss zwischen -90 und 90 liegen.");
        }
        if (longitude != null && (longitude.compareTo(MIN_LNG) < 0 || longitude.compareTo(MAX_LNG) > 0)) {
            throw new IllegalArgumentException("Der Längengrad muss zwischen -180 und 180 liegen.");
        }
        category = category == null ? ActivityCategory.OTHER : category;
        bookingStatus = bookingStatus == null ? BookingStatus.OPEN : bookingStatus;
        if (position < 0) {
            throw new IllegalArgumentException("Die Position in der Tagesliste darf nicht negativ sein.");
        }
    }

    public boolean hasTime() {
        return startTime != null;
    }

    public Activity atPosition(int target) {
        return new Activity(id, tripId, date, startTime, title, category, placeName, latitude, longitude,
                cost, bookingStatus, link, notes, target, createdAt);
    }
}
