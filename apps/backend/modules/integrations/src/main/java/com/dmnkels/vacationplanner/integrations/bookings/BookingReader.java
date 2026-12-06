package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Ordnet die gefundenen Fakten einer Buchung zu (#114). Mit Sprachmodell: Es wählt nur Kennungen aus festen
 * Listen (JSON-Schema mit enum) und nennt Namen, die der Code gegen den Text prüft. Ohne Sprachmodell: nur der
 * eindeutige Fall eines einzelnen Flugs.
 */
@Component
public class BookingReader {

    static final int MAX_TEXT = 6000;
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Du wählst Werte nur aus den vorgegebenen Kennungen.";

    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public BookingReader(TextUnderstanding llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
    }

    public Optional<BookingDraft> read(String text, BookingFacts facts) {
        if (llm.available()) {
            Optional<BookingDraft> draft = llm.structured(new TextUnderstanding.Task(SYSTEM, prompt(text, facts), schema(facts), 700))
                    .map(answer -> accept(answer, text, facts));
            if (draft.isPresent() && !draft.get().isEmpty()) {
                return draft;
            }
        }
        return simpleFlight(facts);
    }

    String prompt(String text, BookingFacts facts) {
        StringBuilder p = new StringBuilder("Bestätigung:\n\"\"\"\n")
                .append(text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text).append("\n\"\"\"\n\nGefundene Werte:\n");
        list(p, "Daten", facts.dates());
        list(p, "Uhrzeiten", facts.times());
        list(p, "Beträge", facts.amounts());
        list(p, "Flughäfen", facts.airports());
        list(p, "Flugnummern", facts.flights());
        list(p, "Buchungsnummern", facts.references());
        p.append("""

                Ordne die Buchung zu. Für jeden Flug (auch Rückflug und jede Teilstrecke beim Umsteigen) Flugnummer,
                Abflug- und Ankunftsflughafen, Datum und Uhrzeit von Abflug und Ankunft – jeweils als Kennung aus der
                Liste oben. Für eine Unterkunft: Name und Adresse genau wie im Text, Check-in und Check-out als
                Kennungen. Gesamtpreis: der Betrag, der insgesamt zu zahlen ist (nicht Steuern oder Anzahlung).
                Leere Zeichenkette, wenn etwas fehlt.""");
        return p.toString();
    }

    private static <T> void list(StringBuilder p, String label, List<BookingFacts.Fact<T>> facts) {
        if (facts.isEmpty()) {
            return;
        }
        p.append(label).append(":\n");
        for (BookingFacts.Fact<T> f : facts) {
            p.append("  ").append(f.id()).append(" = ").append(show(f.value())).append("   (Zeile: ").append(f.context()).append(")\n");
        }
    }

    private static String show(Object value) {
        if (value instanceof BookingFacts.Amount a) {
            return a.amount().toPlainString() + " " + a.currency();
        }
        return String.valueOf(value);
    }

    JsonNode schema(BookingFacts facts) {
        ObjectNode schema = json.createObjectNode().put("type", "object");
        ObjectNode props = schema.putObject("properties");
        ObjectNode flight = json.createObjectNode().put("type", "object");
        ObjectNode fp = flight.putObject("properties");
        fp.set("flug", ids(facts.flights()));
        fp.set("von", ids(facts.airports()));
        fp.set("nach", ids(facts.airports()));
        fp.set("abflug_datum", ids(facts.dates()));
        fp.set("abflug_zeit", ids(facts.times()));
        fp.set("ankunft_datum", ids(facts.dates()));
        fp.set("ankunft_zeit", ids(facts.times()));
        required(flight, "flug", "von", "nach", "abflug_datum", "abflug_zeit", "ankunft_datum", "ankunft_zeit");
        ObjectNode flights = props.putObject("fluege").put("type", "array").put("maxItems", 8);
        flights.set("items", flight);

        ObjectNode stay = props.putObject("unterkunft").put("type", "object");
        ObjectNode sp = stay.putObject("properties");
        sp.putObject("name").put("type", "string");
        sp.putObject("adresse").put("type", "string");
        sp.set("checkin_datum", ids(facts.dates()));
        sp.set("checkin_zeit", ids(facts.times()));
        sp.set("checkout_datum", ids(facts.dates()));
        sp.set("checkout_zeit", ids(facts.times()));
        sp.putObject("telefon").put("type", "string");
        sp.putObject("email").put("type", "string");
        required(stay, "name", "adresse", "checkin_datum", "checkin_zeit", "checkout_datum", "checkout_zeit", "telefon", "email");
        props.set("gesamtpreis", ids(facts.amounts()));
        props.set("buchungsnummer", ids(facts.references()));
        required(schema, "fluege", "unterkunft", "gesamtpreis", "buchungsnummer");
        return schema;
    }

    private <T> ObjectNode ids(List<BookingFacts.Fact<T>> facts) {
        ObjectNode node = json.createObjectNode().put("type", "string");
        ArrayNode values = node.putArray("enum");
        values.add("");
        facts.forEach(f -> values.add(f.id()));
        return node;
    }

    private static void required(ObjectNode node, String... names) {
        ArrayNode list = node.putArray("required");
        for (String n : names) {
            list.add(n);
        }
    }

    /** Antwort prüfen: nur bekannte Kennungen, Flüge vollständig, Namen wörtlich im Text. */
    static BookingDraft accept(JsonNode answer, String text, BookingFacts facts) {
        List<BookingDraft.Flight> flights = new ArrayList<>();
        for (JsonNode f : answer.path("fluege")) {
            Optional<String> number = BookingFacts.pick(facts.flights(), f.path("flug").asString(""));
            Optional<String> from = BookingFacts.pick(facts.airports(), f.path("von").asString(""));
            Optional<String> to = BookingFacts.pick(facts.airports(), f.path("nach").asString(""));
            Optional<LocalDate> depDate = BookingFacts.pick(facts.dates(), f.path("abflug_datum").asString(""));
            Optional<LocalTime> depTime = BookingFacts.pick(facts.times(), f.path("abflug_zeit").asString(""));
            Optional<LocalDate> arrDate = BookingFacts.pick(facts.dates(), f.path("ankunft_datum").asString(""));
            Optional<LocalTime> arrTime = BookingFacts.pick(facts.times(), f.path("ankunft_zeit").asString(""));
            if (from.isEmpty() || to.isEmpty() || from.equals(to) || depDate.isEmpty() || depTime.isEmpty() || arrTime.isEmpty()) {
                continue;
            }
            BookingDraft.Flight flight = new BookingDraft.Flight(number.orElse(null), from.get(), to.get(), depDate.get(),
                    depTime.get(), arrDate.orElse(null), arrTime.get());
            if (!flights.contains(flight)) {
                flights.add(flight);
            }
        }
        BookingDraft.Stay stay = null;
        JsonNode s = answer.path("unterkunft");
        Optional<LocalDate> in = BookingFacts.pick(facts.dates(), s.path("checkin_datum").asString(""));
        Optional<LocalDate> out = BookingFacts.pick(facts.dates(), s.path("checkout_datum").asString(""));
        String name = verbatim(text, s.path("name").asString(""), 120);
        if (in.isPresent() && out.isPresent() && out.get().isAfter(in.get()) && name != null) {
            stay = new BookingDraft.Stay(name, verbatim(text, s.path("adresse").asString(""), 200), in.get(),
                    BookingFacts.pick(facts.times(), s.path("checkin_zeit").asString("")).orElse(null), out.get(),
                    BookingFacts.pick(facts.times(), s.path("checkout_zeit").asString("")).orElse(null),
                    verbatim(text, s.path("telefon").asString(""), 40), email(text, s.path("email").asString("")));
        }
        Optional<BookingFacts.Amount> total = BookingFacts.pick(facts.amounts(), answer.path("gesamtpreis").asString(""));
        String reference = BookingFacts.pick(facts.references(), answer.path("buchungsnummer").asString(""))
                .orElse(facts.references().size() == 1 ? facts.references().get(0).value() : null);
        return new BookingDraft(flights, stay, total.map(BookingFacts.Amount::amount).orElse(null),
                total.map(BookingFacts.Amount::currency).orElse(null), reference);
    }

    /** Ohne Sprachmodell: genau eine Flugnummer, zwei Flughäfen, zwei Uhrzeiten – dann ist der Flug eindeutig. */
    static Optional<BookingDraft> simpleFlight(BookingFacts facts) {
        if (facts.flights().size() != 1 || facts.airports().size() != 2 || facts.times().size() < 2 || facts.dates().isEmpty()) {
            return Optional.empty();
        }
        LocalDate day = facts.dates().get(0).value();
        BookingDraft.Flight flight = new BookingDraft.Flight(facts.flights().get(0).value(), facts.airports().get(0).value(),
                facts.airports().get(1).value(), day, facts.times().get(0).value(),
                facts.dates().size() > 1 ? facts.dates().get(1).value() : null, facts.times().get(1).value());
        String reference = facts.references().size() == 1 ? facts.references().get(0).value() : null;
        return Optional.of(new BookingDraft(List.of(flight), null, null, null, reference));
    }

    /** Den Wert nur übernehmen, wenn er (ohne Rücksicht auf Leerzeichen und Groß/klein) im Text steht. */
    static String verbatim(String text, String value, int max) {
        String v = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if (v.length() < 2 || v.length() > max) {
            return null;
        }
        String haystack = text.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return haystack.contains(v.toLowerCase(Locale.ROOT)) ? v : null;
    }

    private static String email(String text, String value) {
        String v = verbatim(text, value, 120);
        return v != null && v.matches("[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}") ? v : null;
    }
}
