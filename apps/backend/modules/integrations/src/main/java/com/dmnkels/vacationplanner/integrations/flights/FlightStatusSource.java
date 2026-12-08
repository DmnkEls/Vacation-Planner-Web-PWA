package com.dmnkels.vacationplanner.integrations.flights;

import java.time.LocalDate;
import java.util.Optional;

/** Quelle für den Flugstatus; im Betrieb OAG (#159), in Tests ein Fake. */
public interface FlightStatusSource {

    /** Ob ein Zugang eingerichtet ist. Ohne Schlüssel fragt die Anwendung nichts ab und zeigt nichts an. */
    boolean available();

    /**
     * Status eines Flugs am Abflugtag (Ortszeit). Leer, wenn der Anbieter den Flug (noch) nicht kennt.
     *
     * @throws FlightLookupException wenn der Anbieter nicht erreichbar ist oder Unlesbares liefert
     */
    Optional<FlightStatus> lookup(FlightNumbers.Parsed flight, LocalDate departureDay, String fromCode, String toCode);

    /** Abfrage gescheitert; {@code rateLimited} heißt: der Anbieter bittet, langsamer zu fragen (HTTP 429). */
    class FlightLookupException extends RuntimeException {
        private final boolean rateLimited;

        public FlightLookupException(String message, boolean rateLimited, Throwable cause) {
            super(message, cause);
            this.rateLimited = rateLimited;
        }

        public boolean rateLimited() {
            return rateLimited;
        }
    }
}
