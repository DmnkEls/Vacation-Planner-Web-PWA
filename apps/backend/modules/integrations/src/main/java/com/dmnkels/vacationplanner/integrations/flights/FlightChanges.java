package com.dmnkels.vacationplanner.integrations.flights;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Entscheidet, ob sich ein Flug so geändert hat, dass die Reisenden benachrichtigt werden (#159), und schreibt den Text.
 * Verglichen wird immer mit dem Stand der letzten Nachricht, beim ersten Mal mit der eingetragenen Zeit – so gibt es
 * bei einer Verspätung, die langsam wächst, nicht alle fünf Minuten eine Meldung.
 */
final class FlightChanges {

    static final Duration DEPARTURE_THRESHOLD = Duration.ofMinutes(15);
    static final Duration ARRIVAL_THRESHOLD = Duration.ofMinutes(30);

    /** Nach dem Abflug: ab hier zeigt die App „Verspätet“; wurde noch nichts gemeldet, kommt dazu eine Nachricht. */
    static final Duration FIRST_DELAY_THRESHOLD = Duration.ofMinutes(15);

    static final String CANCELLED = "CANCELLED";
    static final String DIVERTED = "DIVERTED";
    static final String DELAYED = "DELAYED";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Die Nachricht und der Stand, den das System danach als „bekannt gemacht“ merkt. */
    record Change(String title, String body, OffsetDateTime notifiedDeparture, OffsetDateTime notifiedArrival,
                  String notifiedState) {
    }

    /** Der Flug, wie der Nutzer ihn eingetragen hat, und der Stand der letzten Nachricht (alles darf leer sein). */
    record Known(String label, String fromCode, String toCode, OffsetDateTime plannedDeparture,
                 OffsetDateTime plannedArrival, OffsetDateTime notifiedDeparture, OffsetDateTime notifiedArrival,
                 String notifiedState) {
    }

    private FlightChanges() {
    }

    static Optional<Change> detect(Known known, FlightStatus status) {
        if (status == null) {
            return Optional.empty();
        }
        if (status.cancelled()) {
            if (CANCELLED.equals(known.notifiedState())) {
                return Optional.empty();
            }
            return Optional.of(new Change("Flug " + known.label() + " ausgefallen",
                    known.label() + " " + route(known) + " ist laut Flugdaten ausgefallen. Bitte bei der Airline nach einer Umbuchung fragen.",
                    known.notifiedDeparture(), known.notifiedArrival(), CANCELLED));
        }
        if (status.diverted()) {
            if (DIVERTED.equals(known.notifiedState())) {
                return Optional.empty();
            }
            return Optional.of(new Change("Flug " + known.label() + " umgeleitet",
                    known.label() + " " + route(known) + " wird laut Flugdaten zu einem anderen Flughafen umgeleitet.",
                    known.notifiedDeparture(), known.notifiedArrival(), DIVERTED));
        }
        if (status.arrived()) {
            return Optional.empty();
        }
        return status.departed() ? arrivalChange(known, status) : departureChange(known, status);
    }

    private static Optional<Change> departureChange(Known known, FlightStatus status) {
        OffsetDateTime expected = status.expectedDeparture();
        if (expected == null) {
            return Optional.empty();
        }
        OffsetDateTime reference = known.notifiedDeparture() != null ? known.notifiedDeparture() : known.plannedDeparture();
        long shift = minutes(reference, expected);
        long late = minutes(known.plannedDeparture(), expected);
        // Wieder (fast) pünktlich nach einer Verspätungsmeldung: das zuerst, sonst käme „5 Min. später“.
        if (DELAYED.equals(known.notifiedState()) && Math.abs(late) < DEPARTURE_THRESHOLD.toMinutes()) {
            return Optional.of(new Change("Flug " + known.label() + ": wieder planmäßig",
                    "Abflug " + known.fromCode() + " ist wieder um " + TIME.format(known.plannedDeparture()) + " Uhr vorgesehen.",
                    expected, status.expectedArrival(), null));
        }
        if (Math.abs(shift) < DEPARTURE_THRESHOLD.toMinutes()) {
            return Optional.empty();
        }
        StringBuilder body = new StringBuilder("Abflug ").append(known.fromCode()).append(" jetzt ")
                .append(TIME.format(expected)).append(" statt ").append(TIME.format(known.plannedDeparture())).append(" Uhr");
        if (status.expectedArrival() != null) {
            body.append(", Ankunft ").append(known.toCode()).append(" ").append(TIME.format(status.expectedArrival()))
                    .append(" statt ").append(TIME.format(known.plannedArrival())).append(" Uhr");
        }
        body.append('.');
        if (status.departureGate() != null) {
            body.append(" Gate ").append(status.departureGate()).append('.');
        }
        return Optional.of(new Change("Flug " + known.label() + ": " + describe(late), body.toString(),
                expected, status.expectedArrival(), DELAYED));
    }

    private static Optional<Change> arrivalChange(Known known, FlightStatus status) {
        OffsetDateTime expected = status.expectedArrival();
        if (expected == null) {
            return lateDeparture(known, status);
        }
        OffsetDateTime reference = known.notifiedArrival() != null ? known.notifiedArrival() : known.plannedArrival();
        long shift = minutes(reference, expected);
        long late = minutes(known.plannedArrival(), expected);
        boolean firstDelay = known.notifiedState() == null && late >= FIRST_DELAY_THRESHOLD.toMinutes();
        if (!firstDelay && Math.abs(shift) < ARRIVAL_THRESHOLD.toMinutes()) {
            return Optional.empty();
        }
        String body = "Landung " + known.toCode() + " jetzt voraussichtlich " + TIME.format(expected) + " statt "
                + TIME.format(known.plannedArrival()) + " Uhr.";
        return Optional.of(new Change("Flug " + known.label() + ": Ankunft " + describe(late), body,
                status.expectedDeparture(), expected, DELAYED));
    }

    /** Schon in der Luft, ohne erwartete Landung: der verspätete Abflug, falls davon noch nichts gemeldet wurde. */
    private static Optional<Change> lateDeparture(Known known, FlightStatus status) {
        OffsetDateTime departed = status.expectedDeparture();
        if (departed == null || known.notifiedState() != null) {
            return Optional.empty();
        }
        long late = minutes(known.plannedDeparture(), departed);
        if (late < FIRST_DELAY_THRESHOLD.toMinutes()) {
            return Optional.empty();
        }
        String body = "Abflug " + known.fromCode() + " war " + TIME.format(departed) + " statt "
                + TIME.format(known.plannedDeparture()) + " Uhr.";
        return Optional.of(new Change("Flug " + known.label() + ": " + describe(late), body,
                departed, known.notifiedArrival(), DELAYED));
    }

    private static String route(Known known) {
        return known.fromCode() + " → " + known.toCode();
    }

    private static long minutes(OffsetDateTime from, OffsetDateTime to) {
        return Duration.between(from.toInstant(), to.toInstant()).toMinutes();
    }

    /** „25 Min. später“, „1 Std. 05 Min. später“, „20 Min. früher“. */
    static String describe(long minutes) {
        long abs = Math.abs(minutes);
        String amount = abs >= 60 ? String.format("%d Std. %02d Min.", abs / 60, abs % 60) : abs + " Min.";
        return amount + (minutes >= 0 ? " später" : " früher");
    }
}
