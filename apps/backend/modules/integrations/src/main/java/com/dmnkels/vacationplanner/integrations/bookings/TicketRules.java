package com.dmnkels.vacationplanner.integrations.bookings;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Tickets ohne Sprachmodell: Eine Zeile mit einem Tour- oder Ticketwort (Tour, Führung, Eintritt, Ticket …) und genau
 * einem Datum ist ein Ticket. Der Titel ist die Zeile ohne Datum und Uhrzeit, wörtlich aus dem Text. Mehrdeutige
 * Zeilen (zwei Daten) bleiben liegen; die Prüfliste des Imports zeigt die übernommenen Tickets vor dem Speichern.
 */
final class TicketRules {

    static final int MAX_TICKETS = 6;

    private static final Pattern TICKET_WORD = Pattern.compile(
            "(?i)\\b(tour|touren|führung|fuehrung|eintritt|ticket|tickets|ausflug|erlebnis|excursion|guided|admission)\\b");
    private static final Pattern DATE_TOKEN = Pattern.compile(
            "\\b\\d{1,2}\\.\\d{1,2}\\.(\\d{2,4})?|\\b\\d{4}-\\d{2}-\\d{2}\\b");
    private static final Pattern TIME_TOKEN = Pattern.compile("\\b\\d{1,2}:\\d{2}(\\s*Uhr)?\\b|\\b\\d{1,2}\\s*Uhr\\b");
    private static final Pattern CONNECTORS = Pattern.compile("(?i)\\b(am|um|on|at|den|der|dem)\\b");
    private static final Pattern EDGE_JUNK = Pattern.compile("^[\\s\\-–—|·:,;]+|[\\s\\-–—|·:,;]+$");

    private TicketRules() {
    }

    /** Tickets aus den Zeilen des Textes; höchstens {@value #MAX_TICKETS}, ohne Doppelte. */
    static List<BookingDraft.Ticket> of(String text, LocalDate today) {
        List<BookingDraft.Ticket> tickets = new ArrayList<>();
        if (text == null) {
            return tickets;
        }
        for (String raw : text.split("\\R")) {
            String line = raw.replaceAll("\\s+", " ").trim();
            if (line.length() < 6 || line.length() > 160 || !TICKET_WORD.matcher(line).find()) {
                continue;
            }
            BookingFacts facts = BookingFacts.of(line, today, code -> false);
            if (facts.dates().size() != 1 || facts.times().size() > 1) {
                continue;
            }
            LocalDate day = facts.dates().get(0).value();
            LocalTime time = facts.times().isEmpty() ? null : facts.times().get(0).value();
            Optional<String> title = titleOf(line);
            if (title.isEmpty()) {
                continue;
            }
            BookingDraft.Ticket ticket = new BookingDraft.Ticket(title.get(), null, day, time);
            if (!tickets.contains(ticket)) {
                tickets.add(ticket);
            }
            if (tickets.size() == MAX_TICKETS) {
                break;
            }
        }
        return tickets;
    }

    /** Titel: die Zeile ohne Datum, Uhrzeit und Verbindungswörter, Satzzeichen an den Rändern entfernt. */
    static Optional<String> titleOf(String line) {
        String t = DATE_TOKEN.matcher(line).replaceAll(" ");
        t = TIME_TOKEN.matcher(t).replaceAll(" ");
        t = CONNECTORS.matcher(t).replaceAll(" ");
        t = EDGE_JUNK.matcher(t.replaceAll("\\s+", " ").trim()).replaceAll("");
        return t.length() >= 3 && t.length() <= 120 ? Optional.of(t) : Optional.empty();
    }
}
