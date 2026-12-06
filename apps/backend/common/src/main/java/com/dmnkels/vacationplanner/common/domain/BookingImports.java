package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Ports für „Buchung importieren“ (#114): Das Modul {@code integrations} liest Bestätigungen aus und legt über diese
 * Ports Strecken und Unterkünfte an, ohne {@code itinerary} oder {@code accommodation} zu kennen (ADR-0002).
 * Ohne Umsetzung gibt es keinen Import dieser Art.
 */
public final class BookingImports {

    private BookingImports() {
    }

    /** Ein Flughafen aus dem Verzeichnis, wie ihn der Import zum Prüfen von Codes braucht. */
    public record AirportFact(String iata, String name, String city, String country, BigDecimal latitude,
                              BigDecimal longitude) {
    }

    /** Eine erkannte Strecke. {@code mode}: FLIGHT, TRAIN, FERRY, CAR oder OTHER. */
    public record ImportedRoute(String mode, String fromCode, String fromName, String toCode, String toName,
                                OffsetDateTime departureAt, OffsetDateTime arrivalAt, String number,
                                String bookingReference, BigDecimal amount, String currency, BigDecimal exchangeRate,
                                String notes) {
    }

    /** Eine erkannte Unterkunft; Betrag für den ganzen Aufenthalt. */
    public record ImportedStay(String name, String address, BigDecimal latitude, BigDecimal longitude,
                               LocalDate checkInDate, LocalTime checkInTime, LocalDate checkOutDate,
                               LocalTime checkOutTime, String bookingReference, BigDecimal amount, String currency,
                               BigDecimal exchangeRate, String contactPhone, String contactEmail, String notes) {
    }

    /** Umgesetzt von {@code itinerary}. */
    public interface Routes {

        Optional<AirportFact> airport(String iata);

        /** Legt die Strecke an; Fehler in den Angaben als {@link IllegalArgumentException}. */
        UUID add(UUID tripId, ImportedRoute route);

        /** Gibt es schon eine Strecke mit dieser Nummer (z. B. LH 1172) am selben Abfahrtstag? */
        boolean has(UUID tripId, String number, LocalDate departureDay);
    }

    /** Umgesetzt von {@code accommodation}. */
    public interface Stays {

        /** Legt die Unterkunft an – gebucht, wenn der Zeitraum passt, sonst „im Blick“. */
        UUID add(UUID tripId, ImportedStay stay);

        boolean hasBookingReference(UUID tripId, String bookingReference);
    }
}
