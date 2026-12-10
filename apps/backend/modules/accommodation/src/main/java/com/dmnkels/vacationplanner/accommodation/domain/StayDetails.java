package com.dmnkels.vacationplanner.accommodation.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Die Unterbringung einer Unterkunft (#20): Check-in und Check-out mit Uhrzeit, Adresse,
 * Buchungsreferenz und Kontakt. Jedes Feld ist optional – nur Check-in und Check-out gehören
 zusammen. Eine gebuchte Unterkunft braucht beide Daten ({@code AccommodationService}).
 *
 * <p>Zahlungen gehören hier nicht her: An- und Restzahlung einer Unterkunft sind Kostenpositionen
 * mit Zahlungen im Budget (ADR-0018). Stünden sie zusätzlich hier, wäre dieselbe Anzahlung zweimal
 * eine Frist.
 *
 * <p>Zeiträume werden nach Nächten verglichen: Auschecken am 20. und Einchecken am 20. ist keine
 * Überschneidung, egal welche Uhrzeiten dabeistehen – eine Nacht verbringt man nur an einem Ort. So fällt
 * auch eine Kreuzfahrt nicht durch, deren Ausschiffung bis 16 Uhr dauert, während das Hotel ab 15 Uhr gilt.
 *
 * <p>Kreuzfahrt: {@link #portCalls()} ist der Hafenplan des Schiffs – je Tag ein Hafen oder ein Seetag,
 * alle Tage innerhalb von Check-in bis Check-out. Leer bei gewöhnlichen Unterkünften.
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
        String contactEmail,
        List<PortCall> portCalls) {

    /** Höchstzahl der Tage im Hafenplan. */
    public static final int MAX_PORT_CALLS = 120;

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
        portCalls = portCalls == null ? List.of()
                : portCalls.stream().sorted(Comparator.comparing(PortCall::date)).toList();
        if (!portCalls.isEmpty()) {
            if (checkInDate == null) {
                throw new IllegalArgumentException("Ein Hafenplan braucht den Zeitraum der Kreuzfahrt (Check-in und Check-out).");
            }
            if (portCalls.size() > MAX_PORT_CALLS) {
                throw new IllegalArgumentException("Der Hafenplan darf höchstens " + MAX_PORT_CALLS + " Tage haben.");
            }
            Set<LocalDate> seen = new HashSet<>();
            for (PortCall call : portCalls) {
                if (!seen.add(call.date())) {
                    throw new IllegalArgumentException("Der " + call.date() + " steht zweimal im Hafenplan.");
                }
                if (call.date().isBefore(checkInDate) || call.date().isAfter(checkOutDate)) {
                    throw new IllegalArgumentException("Der " + call.date() + " liegt nicht im Zeitraum der Kreuzfahrt.");
                }
            }
        }
    }

    /** Ohne Hafenplan – gewöhnliche Unterkünfte und bestehender Code. */
    public StayDetails(LocalDate checkInDate, LocalTime checkInTime, LocalDate checkOutDate, LocalTime checkOutTime,
            String address, String bookingReference, String contactName, String contactPhone, String contactEmail) {
        this(checkInDate, checkInTime, checkOutDate, checkOutTime, address, bookingReference, contactName,
                contactPhone, contactEmail, List.of());
    }

    /** Wahr bei einer Kreuzfahrt mit Hafenplan. */
    public boolean isCruise() {
        return !portCalls.isEmpty();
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

    /** Wahr, wenn beide einen Zeitraum haben und mindestens eine Nacht gemeinsam haben. */
    public boolean overlaps(StayDetails other) {
        if (!isDated() || !other.isDated()) {
            return false;
        }
        return checkInDate.isBefore(other.checkOutDate) && checkOutDate.isAfter(other.checkInDate);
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
