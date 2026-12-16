package com.dmnkels.vacationplanner.common.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Ports für „Buchung importieren“ (#114): Das Modul {@code integrations} liest Bestätigungen aus und legt über diese
 * Ports Strecken (Flug, Bahn, Fähre, Mietwagen), Unterkünfte und Aktivitäten (Tickets) an, ohne {@code itinerary},
 * {@code accommodation} oder {@code activities} zu kennen (ADR-0002).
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
                                String notes, BigDecimal fromLatitude, BigDecimal fromLongitude,
                                BigDecimal toLatitude, BigDecimal toLongitude) {

        /** Ohne Koordinaten (Flüge, Züge, Fähren): wie bisher. */
        public ImportedRoute(String mode, String fromCode, String fromName, String toCode, String toName,
                             OffsetDateTime departureAt, OffsetDateTime arrivalAt, String number,
                             String bookingReference, BigDecimal amount, String currency, BigDecimal exchangeRate,
                             String notes) {
            this(mode, fromCode, fromName, toCode, toName, departureAt, arrivalAt, number, bookingReference, amount,
                    currency, exchangeRate, notes, null, null, null, null);
        }
    }

    /**
     * Eine erkannte Unterkunft; Betrag für den ganzen Aufenthalt. {@code placeName} ist der Ort (z. B. „Carvoeiro,
     * Portugal“), {@code board} die Verpflegung als Name: NONE, BREAKFAST, HALF_BOARD, FULL_BOARD, ALL_INCLUSIVE –
     * leer, wenn der Beleg nichts dazu sagt.
     */
    public record ImportedStay(String name, String address, String placeName, BigDecimal latitude, BigDecimal longitude,
                               LocalDate checkInDate, LocalTime checkInTime, LocalDate checkOutDate,
                               LocalTime checkOutTime, String bookingReference, BigDecimal amount, String currency,
                               BigDecimal exchangeRate, String contactPhone, String contactEmail, String board,
                               String notes) {
    }

    /** Die angelegte Unterkunft; {@code notBookedReason} sagt, warum sie nur „im Blick“ steht – leer, wenn gebucht. */
    public record AddedStay(UUID id, String notBookedReason) {
    }

    /** Ein erkanntes Ticket (Eintritt, Führung, Ausflug) – wird zur Aktivität des Tages. */
    public record ImportedActivity(String title, String placeName, LocalDate date, LocalTime startTime,
                                   String bookingReference, BigDecimal amount, String currency, BigDecimal exchangeRate,
                                   String notes) {
    }

    /** Umgesetzt von {@code itinerary}. */
    public interface Routes {

        Optional<AirportFact> airport(String iata);

        /** Legt die Strecke an; Fehler in den Angaben als {@link IllegalArgumentException}. */
        UUID add(UUID tripId, ImportedRoute route);

        /** Strecke mit Koordinaten (Mietwagen-Stationen). Standard: wie {@link #add}. */
        default UUID addWithCoordinates(UUID tripId, ImportedRoute route) {
            return add(tripId, route);
        }

        /** Gibt es schon eine Strecke mit dieser Nummer (z. B. LH 1172) am selben Abfahrtstag? */
        boolean has(UUID tripId, String number, LocalDate departureDay);

        /** Gibt es schon eine Strecke mit dieser Buchungsnummer – dann ist die Buchung schon eingetragen. */
        boolean hasBookingReference(UUID tripId, String bookingReference);
    }

    /** Umgesetzt von {@code activities}. */
    public interface Activities {

        /** Legt die Aktivität als „gebucht“ an; Fehler in den Angaben (z. B. Tag außerhalb der Reise) als
         * {@link IllegalArgumentException}. */
        UUID add(UUID tripId, ImportedActivity activity);

        /** Gibt es an diesem Tag schon eine Aktivität mit diesem Titel? */
        boolean has(UUID tripId, String title, LocalDate date);
    }

    /** Umgesetzt von {@code accommodation}. */
    public interface Stays {

        /**
         * Legt die Unterkunft an – gebucht, wenn der Zeitraum passt, sonst „im Blick“ mit dem Grund. Wirft nur, wenn
         * sie gar nicht angelegt werden kann.
         */
        AddedStay add(UUID tripId, ImportedStay stay);

        boolean hasBookingReference(UUID tripId, String bookingReference);
    }
}
