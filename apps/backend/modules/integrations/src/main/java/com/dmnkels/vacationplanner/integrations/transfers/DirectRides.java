package com.dmnkels.vacationplanner.integrations.transfers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Fahrten ohne Umstieg zwischen Ankunftsort und Unterkunft (#17). Alle Zeiten in der Ortszeit der Haltestelle.
 *
 * @param status      OK, NONE_IN_WINDOW (Linie gibt es, in den Stunden fährt nichts), NO_LINE (keine direkte Linie oder
 *                    kein freier Fahrplan) oder UNAVAILABLE (kein Schlüssel, Kontingent verbraucht, Dienst antwortet nicht)
 * @param windowStart Beginn des abgesuchten Zeitraums
 * @param windowEnd   Ende des abgesuchten Zeitraums
 * @param comparedDay gesetzt, wenn der Fahrplan für den Reisetag fehlt: Tag, von dem die Fahrten stammen
 */
public record DirectRides(String status, LocalDateTime windowStart, LocalDateTime windowEnd, LocalDate comparedDay,
                          Instant fetchedAt, List<Ride> rides) {

    /**
     * @param mode        BUS, TRAM, METRO, RAIL, FERRY oder OTHER
     * @param line        Liniennummer oder -name
     * @param headsign    Fahrtziel, leer wenn unbekannt
     * @param leaveAt     Aufbruch, mit Fußweg von der Unterkunft (Rückweg), sonst gleich {@code boardAt}
     * @param arriveAt    Ankunft, mit Fußweg zur Unterkunft (Hinweg), sonst gleich {@code alightAt}
     * @param walkMinutes geschätzter Fußweg zwischen Haltestelle und Unterkunft
     */
    public record Ride(String mode, String line, String headsign, LocalDateTime leaveAt, String boardStop,
                       LocalDateTime boardAt, String alightStop, LocalDateTime alightAt, LocalDateTime arriveAt,
                       int walkMinutes) {
    }
}
