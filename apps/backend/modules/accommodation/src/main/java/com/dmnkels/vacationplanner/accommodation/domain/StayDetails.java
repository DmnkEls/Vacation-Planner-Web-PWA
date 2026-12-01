package com.dmnkels.vacationplanner.accommodation.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

/**
 * Die Unterbringung einer Unterkunft (#20): Check-in und Check-out mit Uhrzeit, Adresse,
 * Buchungsreferenz und Kontakt. Jedes Feld ist optional – nur Check-in und Check-out gehören
 zusammen. Eine gebuchte Unterkunft braucht beide Daten ({@code AccommodationService}).
 *
 * <p>Zahlungen gehören hier nicht her: An- und Restzahlung einer Unterkunft sind Kostenpositionen
 * mit Zahlungen im Budget (ADR-0018). Stünden sie zusätzlich hier, wäre dieselbe Anzahlung zweimal
 * eine Frist.
 *
 * <p>Zeiträume werden mit Uhrzeit verglichen: Auschecken um 11 Uhr und Einchecken am selben Tag um
 * 15 Uhr ist keine Überschneidung. Ohne Uhrzeit gilt für beide der Beginn des Tages.
 */
public record StayDetails(
        LocalDate checkInDate,
        LocalTime checkInTime,
        LocalDate checkOutDate,
        LocalTime checkOutTime,
        String address,
        String bookingReference,
        String contactName,
        String contactPhone,
        String contactEmail) {

    /** Nichts bekannt – Optionen ohne Angaben zum Aufenthalt. */
    public static final StayDetails NONE = new StayDetails(null, null, null, null, null, null, null, null, null);

    public StayDetails {
        address = blankToNull(address);
        bookingReference = blankToNull(bookingReference);
        contactName = blankToNull(contactName);
        contactPhone = blankToNull(contactPhone);
        contactEmail = blankToNull(contactEmail);
        if ((checkInDate == null) != (checkOutDate == null)) {
            throw new IllegalArgumentException("Check-in und Check-out gehören zusammen – trag beide Daten ein.");
        }
        if (checkInDate != null && !checkOutDate.isAfter(checkInDate)) {
            throw new IllegalArgumentException("Der Check-out muss nach dem Check-in liegen.");
        }
    }

    public boolean isDated() {
        return checkInDate != null;
    }

    /** Nächte des Aufenthalts; 0 ohne Zeitraum. */
    public long nights() {
        return checkInDate == null ? 0 : ChronoUnit.DAYS.between(checkInDate, checkOutDate);
    }

    /** Check-in als Zeitpunkt; ohne Uhrzeit der Beginn des Tages. */
    public LocalDateTime checkInAt() {
        return checkInDate == null ? null : checkInDate.atTime(checkInTime == null ? LocalTime.MIDNIGHT : checkInTime);
    }

    /** Check-out als Zeitpunkt; ohne Uhrzeit der Beginn des Tages. */
    public LocalDateTime checkOutAt() {
        return checkOutDate == null ? null : checkOutDate.atTime(checkOutTime == null ? LocalTime.MIDNIGHT : checkOutTime);
    }

    /** Wahr, wenn beide einen Zeitraum haben und sich diese schneiden. */
    public boolean overlaps(StayDetails other) {
        if (!isDated() || !other.isDated()) {
            return false;
        }
        return checkInAt().isBefore(other.checkOutAt()) && checkOutAt().isAfter(other.checkInAt());
    }

    /** Wahr, wenn die Nacht dieses Tages hier verbracht wird – der Check-out-Tag gehört nicht mehr dazu. */
    public boolean covers(LocalDate day) {
        return isDated() && !day.isBefore(checkInDate) && day.isBefore(checkOutDate);
    }

    /** Wahr, wenn der Aufenthalt vollständig im Zeitraum liegt (beide Grenzen eingeschlossen). */
    public boolean isWithin(LocalDate from, LocalDate to) {
        return isDated() && !checkInDate.isBefore(from) && !checkOutDate.isAfter(to);
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
