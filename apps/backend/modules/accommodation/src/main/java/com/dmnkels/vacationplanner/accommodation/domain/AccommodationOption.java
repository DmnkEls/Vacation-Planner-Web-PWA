package com.dmnkels.vacationplanner.accommodation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Unterkunfts-Option einer Reise (#19). Details lassen sich jederzeit ändern, der Status über
 * {@link #withStatus}, die Reihenfolge über {@link #atPosition}. Gebuchte Optionen sind die
 * Unterkünfte der Reise; ihre Unterbringung (#20) steht in {@link #stay()}.
 */
public record AccommodationOption(
        UUID id,
        UUID tripId,
        String name,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        String link,
        OptionPrice price,
        LocalDate freeCancellationUntil,
        String cancellationTerms,
        Board board,
        String notes,
        StayDetails stay,
        int position,
        OptionStatus status,
        Instant createdAt) {

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LNG = new BigDecimal("-180");
    private static final BigDecimal MAX_LNG = new BigDecimal("180");

    public AccommodationOption {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Der Name der Unterkunft darf nicht leer sein.");
        }
        name = name.trim();
        if (latitude != null && (latitude.compareTo(MIN_LAT) < 0 || latitude.compareTo(MAX_LAT) > 0)) {
            throw new IllegalArgumentException("Der Breitengrad muss zwischen -90 und 90 liegen.");
        }
        if (longitude != null && (longitude.compareTo(MIN_LNG) < 0 || longitude.compareTo(MAX_LNG) > 0)) {
            throw new IllegalArgumentException("Der Längengrad muss zwischen -180 und 180 liegen.");
        }
        board = board == null ? Board.NONE : board;
        stay = stay == null ? StayDetails.NONE : stay;
        if (position < 1) {
            throw new IllegalArgumentException("Die Position in der Reihenfolge muss mindestens 1 sein.");
        }
        status = status == null ? OptionStatus.WATCHING : status;
    }

    public AccommodationOption withStatus(OptionStatus target) {
        return new AccommodationOption(id, tripId, name, placeName, latitude, longitude, link, price,
                freeCancellationUntil, cancellationTerms, board, notes, stay, position, target, createdAt);
    }

    public AccommodationOption atPosition(int newPosition) {
        return new AccommodationOption(id, tripId, name, placeName, latitude, longitude, link, price,
                freeCancellationUntil, cancellationTerms, board, notes, stay, newPosition, status, createdAt);
    }

    public boolean isBooked() {
        return status == OptionStatus.BOOKED;
    }
}
