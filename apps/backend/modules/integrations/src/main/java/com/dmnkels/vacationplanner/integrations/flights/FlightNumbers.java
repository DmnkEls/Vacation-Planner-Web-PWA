package com.dmnkels.vacationplanner.integrations.flights;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Zerlegt eine Flugnummer wie {@code LH 400}, {@code lh0400} oder {@code 4U9525} in Airline-Code und Nummer. */
public final class FlightNumbers {

    /** Airline (IATA, zwei Zeichen) und Nummer ohne führende Nullen. */
    public record Parsed(String carrier, String number) {
        public String display() {
            return carrier + " " + number;
        }
    }

    private static final Pattern FLIGHT = Pattern.compile("^([A-Z0-9]{2})0*(\\d{1,4})$");

    private FlightNumbers() {
    }

    public static Optional<Parsed> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String compact = raw.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
        Matcher m = FLIGHT.matcher(compact);
        if (!m.matches() || m.group(2).equals("0")) {
            return Optional.empty();
        }
        return Optional.of(new Parsed(m.group(1), m.group(2)));
    }
}
