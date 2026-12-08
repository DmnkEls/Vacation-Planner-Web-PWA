package com.dmnkels.vacationplanner.integrations.flights;

import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;

/**
 * Liest die Antwort der OAG Flight Info API ({@code flight-instances}, {@code Content=Status}). Gebaut nach einer
 * echten Antwort (LH 400, 8.12.2026): {@code data[]} mit {@code departure}/{@code arrival} (Plan) und
 * {@code statusDetails[]} mit {@code estimatedTime}/{@code actualTime} je {@code outGate} bzw. {@code inGate}.
 *
 * <p>Der Wert von {@code state} ist nur für {@code InGate} und {@code InAir} belegt; Ausfall und Umleitung werden an
 * einem Wort wie „cancel“ bzw. „divert“ erkannt.
 */
final class OagResponseParser {

    private OagResponseParser() {
    }

    /** Nimmt den Eintrag, der zu Start und Ziel (IATA) passt, und liest seinen Status; leer ohne Treffer. */
    static Optional<FlightStatus> parse(JsonNode root, String fromCode, String toCode, LocalDate departureDay) {
        JsonNode best = null;
        for (JsonNode entry : root.path("data")) {
            String from = entry.path("departure").path("airport").path("iata").asString("");
            String to = entry.path("arrival").path("airport").path("iata").asString("");
            if (!from.equalsIgnoreCase(fromCode) || !to.equalsIgnoreCase(toCode)) {
                continue;
            }
            String day = entry.path("departure").path("date").path("local").asString("");
            if (departureDay.toString().equals(day)) {
                best = entry;
                break;
            }
            if (best == null) {
                best = entry;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        LocalDateTime scheduledDeparture = local(best.path("departure"));
        LocalDateTime scheduledArrival = local(best.path("arrival"));

        JsonNode detail = best.path("statusDetails").path(0);
        if (detail.isMissingNode() || detail.isNull()) {
            return Optional.of(new FlightStatus(null, false, false, false, false, scheduledDeparture, scheduledArrival,
                    null, null, null, terminal(best.path("departure"), null), terminal(best.path("arrival"), null)));
        }
        String state = detail.path("state").asString("");
        String lower = state.toLowerCase(Locale.ROOT);
        JsonNode dep = detail.path("departure");
        JsonNode arr = detail.path("arrival");

        OffsetDateTime actualOut = offset(dep.path("actualTime").path("outGate"));
        OffsetDateTime estimatedOut = offset(dep.path("estimatedTime").path("outGate"));
        OffsetDateTime actualIn = offset(arr.path("actualTime").path("inGate"));
        OffsetDateTime estimatedIn = offset(arr.path("estimatedTime").path("inGate"));

        return Optional.of(new FlightStatus(
                state.isBlank() ? null : state,
                lower.contains("cancel"),
                lower.contains("divert"),
                actualOut != null,
                actualIn != null,
                scheduledDeparture,
                scheduledArrival,
                actualOut != null ? actualOut : estimatedOut,
                actualIn != null ? actualIn : estimatedIn,
                blankToNull(dep.path("gate").asString("")),
                terminal(best.path("departure"), dep),
                terminal(best.path("arrival"), arr)));
    }

    private static LocalDateTime local(JsonNode side) {
        String date = side.path("date").path("local").asString("");
        String time = side.path("time").path("local").asString("");
        if (date.isBlank() || time.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static OffsetDateTime offset(JsonNode node) {
        String text = node.path("local").asString("");
        if (text.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Das tatsächliche Terminal, sonst das geplante. */
    private static String terminal(JsonNode planned, JsonNode status) {
        String actual = status == null ? "" : status.path("actualTerminal").asString("");
        return blankToNull(actual.isBlank() ? planned.path("terminal").asString("") : actual);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
