package com.dmnkels.vacationplanner.integrations.flights;

import java.time.Duration;
import java.time.Instant;

/**
 * Wann ein Flug erneut abgefragt wird (#159). Die Abfragen sind knapp (kostenloser Tarif): weit vor dem Abflug selten,
 * kurz davor und in der Luft öfter, nach Ankunft nicht mehr. OAG verfolgt Flüge ohnehin erst ab etwa 48 Stunden vor
 * dem Abflug.
 */
final class FlightPolling {

    static final Duration LOOKAHEAD = Duration.ofHours(48);
    static final Duration LOOKBEHIND = Duration.ofHours(24);

    private FlightPolling() {
    }

    /** Abstand zwischen zwei Abfragen für einen Flug zum Zeitpunkt {@code now}. */
    static Duration interval(Instant departure, Instant now) {
        Duration untilDeparture = Duration.between(now, departure);
        if (untilDeparture.compareTo(Duration.ofHours(12)) > 0) {
            return Duration.ofHours(6);
        }
        if (untilDeparture.compareTo(Duration.ofHours(3)) > 0) {
            return Duration.ofHours(2);
        }
        if (untilDeparture.isNegative()) {
            return Duration.ofMinutes(60); // in der Luft
        }
        return Duration.ofMinutes(30);
    }

    /**
     * Ob jetzt abgefragt werden soll: nie nach Ankunft (plus zwei Stunden Puffer) oder wenn Ausfall bzw. Landung
     * schon feststehen; sonst, wenn der Abstand seit der letzten Abfrage um ist.
     */
    static boolean due(Instant departure, Instant arrival, Instant lastChecked, boolean finished, Instant now) {
        if (finished || now.isAfter(arrival.plus(Duration.ofHours(2)))) {
            return false;
        }
        if (Duration.between(now, departure).compareTo(LOOKAHEAD) > 0) {
            return false;
        }
        return lastChecked == null || !lastChecked.plus(interval(departure, now)).isAfter(now);
    }
}
