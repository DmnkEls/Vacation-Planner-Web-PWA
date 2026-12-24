package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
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
 * Listen (JSON-Schema mit enum) und nennt Namen, die der Code gegen den Text prüft. Flüge, Unterkunft, Bahn/Fähre/Bus,
 * Tickets und Mietwagen. Ohne Sprachmodell: nur der eindeutige Fall eines einzelnen Flugs.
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
        LlmUnavailableException unavailable = null;
        if (llm.available()) {
            try {
                Optional<BookingDraft> draft = llm.structuredOrFail(new TextUnderstanding.Task(SYSTEM, prompt(text, facts), schema(facts), 900))
                        .map(answer -> accept(answer, text, facts));
                if (draft.isPresent() && !draft.get().isEmpty()) {
                    return draft;
                }
            } catch (LlmUnavailableException e) {
                unavailable = e;
            }
        }
        Optional<BookingDraft> simple = simpleFlight(facts);
        if (unavailable != null && (simple.isEmpty() || simple.get().isEmpty())) {
            throw unavailable; // ohne Modell und ohne Flug-Muster: nicht „nicht erkannt“, sondern „nicht ausgewertet“
        }
        return simple;
    }

    String prompt(String text, BookingFacts facts) {
        StringBuilder p = new StringBuilder("Bestätigung:\n\"\"\"\n")
                .append(text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text).append("\n\"\"\"\n\nGefundene Werte:\n");
        list(p, "Daten", facts.dates());
        list(p, "Uhrzeiten", facts.times());
        list(p, "Beträge", facts.amounts());
        list(p, "Flughäfen", facts.airports());
        list(p, "Flugnummern", facts.flights());
        list(p, "Zugnummern", facts.trains());
        list(p, "Buchungsnummern", facts.references());
        p.append("""

                Ordne die Buchung zu. Für jeden Flug (auch Rückflug und jede Teilstrecke beim Umsteigen) Flugnummer,
                Abflug- und Ankunftsflughafen, Datum und Uhrzeit von Abflug und Ankunft – jeweils als Kennung aus der
                Liste oben. Für jede Bahn-, Fähr- oder Fernbusfahrt (auch Rückfahrt und Umstieg): Art, Zugnummer als
                Kennung, Start- und Zielbahnhof bzw. -hafen genau wie im Text, Datum und Uhrzeit als Kennungen.
                Für eine Unterkunft: Name und Adresse genau wie im Text, Check-in und Check-out als Kennungen.
                Für Tickets (Eintritt, Führung, Ausflug, Veranstaltung): Titel und Ort genau wie im Text, Tag und
                Uhrzeit als Kennungen. Für einen Mietwagen: Anbieter, Abhol- und Rückgabestation genau wie im Text,
                Abholung und Rückgabe als Kennungen. Gesamtpreis: der Betrag, der insgesamt zu zahlen ist (nicht
                Steuern oder Anzahlung). Leere Zeichenkette oder leere Liste, wenn etwas fehlt.""");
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
        fp.set("von", oneOf(facts.airports()));
        fp.set("nach", oneOf(facts.airports()));
        fp.set("abflug_datum", oneOf(facts.dates()));
        fp.set("abflug_zeit", oneOf(facts.times()));
        fp.set("ankunft_datum", ids(facts.dates()));
        fp.set("ankunft_zeit", oneOf(facts.times()));
        required(flight, "flug", "von", "nach", "abflug_datum", "abflug_zeit", "ankunft_datum", "ankunft_zeit");
        ObjectNode flights = props.putObject("fluege").put("type", "array")
                .put("maxItems", facts.airports().size() < 2 || facts.dates().isEmpty() || facts.times().isEmpty() ? 0 : 8);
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
        ObjectNode journey = json.createObjectNode().put("type", "object");
        ObjectNode jp = journey.putObject("properties");
        ObjectNode kind = jp.putObject("art").put("type", "string");
        kind.putArray("enum").add("TRAIN").add("FERRY").add("BUS");
        jp.set("nummer", ids(facts.trains()));
        jp.putObject("von").put("type", "string").put("minLength", 2);
        jp.putObject("nach").put("type", "string").put("minLength", 2);
        jp.set("abfahrt_datum", oneOf(facts.dates()));
        jp.set("abfahrt_zeit", oneOf(facts.times()));
        jp.set("ankunft_datum", ids(facts.dates()));
        jp.set("ankunft_zeit", oneOf(facts.times()));
        required(journey, "art", "nummer", "von", "nach", "abfahrt_datum", "abfahrt_zeit", "ankunft_datum", "ankunft_zeit");
        ObjectNode journeys = props.putObject("fahrten").put("type", "array")
                .put("maxItems", facts.dates().isEmpty() || facts.times().isEmpty() ? 0 : 8);
        journeys.set("items", journey);

        ObjectNode ticket = json.createObjectNode().put("type", "object");
        ObjectNode tp = ticket.putObject("properties");
        tp.putObject("titel").put("type", "string").put("minLength", 2);
        tp.putObject("ort").put("type", "string");
        tp.set("datum", oneOf(facts.dates()));
        tp.set("zeit", ids(facts.times()));
        required(ticket, "titel", "ort", "datum", "zeit");
        ObjectNode tickets = props.putObject("tickets").put("type", "array").put("maxItems", facts.dates().isEmpty() ? 0 : 6);
        tickets.set("items", ticket);

        ObjectNode car = props.putObject("mietwagen").put("type", "object");
        ObjectNode cp = car.putObject("properties");
        cp.putObject("anbieter").put("type", "string");
        cp.putObject("abholung_ort").put("type", "string");
        cp.set("abholung_datum", ids(facts.dates()));
        cp.set("abholung_zeit", ids(facts.times()));
        cp.putObject("rueckgabe_ort").put("type", "string");
        cp.set("rueckgabe_datum", ids(facts.dates()));
        cp.set("rueckgabe_zeit", ids(facts.times()));
        required(car, "anbieter", "abholung_ort", "abholung_datum", "abholung_zeit", "rueckgabe_ort", "rueckgabe_datum", "rueckgabe_zeit");

        props.set("gesamtpreis", ids(facts.amounts()));
        props.set("buchungsnummer", ids(facts.references()));
        required(schema, "fluege", "fahrten", "unterkunft", "tickets", "mietwagen", "gesamtpreis", "buchungsnummer");
        return schema;
    }

    private <T> ObjectNode ids(List<BookingFacts.Fact<T>> facts) {
        ObjectNode node = json.createObjectNode().put("type", "string");
        ArrayNode values = node.putArray("enum");
        values.add("");
        facts.forEach(f -> values.add(f.id()));
        return node;
    }

    /**
     * Pflichtwert eines Listeneintrags: ohne ihn verwirft {@link #accept} den Eintrag. Dürfte das Modell ihn leer
     * lassen, lieferten manche Modelle (qwen3.5) für jede Fahrt nur leere Felder.
     */
    private <T> ObjectNode oneOf(List<BookingFacts.Fact<T>> facts) {
        ObjectNode node = json.createObjectNode().put("type", "string");
        ArrayNode values = node.putArray("enum");
        facts.forEach(f -> values.add(f.id()));
        if (facts.isEmpty()) {
            values.add("");
        }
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
        List<BookingDraft.Journey> journeys = new ArrayList<>();
        for (JsonNode j : answer.path("fahrten")) {
            String mode = j.path("art").asString("");
            String from = verbatim(text, j.path("von").asString(""), 120);
            String to = verbatim(text, j.path("nach").asString(""), 120);
            Optional<LocalDate> depDate = BookingFacts.pick(facts.dates(), j.path("abfahrt_datum").asString(""));
            Optional<LocalTime> depTime = BookingFacts.pick(facts.times(), j.path("abfahrt_zeit").asString(""));
            Optional<LocalTime> arrTime = BookingFacts.pick(facts.times(), j.path("ankunft_zeit").asString(""));
            if (!List.of("TRAIN", "FERRY", "BUS").contains(mode) || from == null || to == null || from.equalsIgnoreCase(to)
                    || depDate.isEmpty() || depTime.isEmpty() || arrTime.isEmpty()) {
                continue;
            }
            boolean ferry = "FERRY".equals(mode);
            String train = BookingFacts.pick(facts.trains(), j.path("nummer").asString(""))
                    .orElseGet(() -> ferry ? null : trainFor(facts, from, depTime.get(), answer.path("fahrten").size()));
            BookingDraft.Journey journey = new BookingDraft.Journey(train != null && !ferry ? "TRAIN" : mode(mode, text), train, from, to, depDate.get(),
                    depTime.get(), BookingFacts.pick(facts.dates(), j.path("ankunft_datum").asString("")).orElse(null),
                    arrTime.get());
            if (!journeys.contains(journey)) {
                journeys.add(journey);
            }
        }
        List<BookingDraft.Ticket> tickets = new ArrayList<>();
        for (JsonNode t : answer.path("tickets")) {
            String title = verbatim(text, t.path("titel").asString(""), 120);
            Optional<LocalDate> day = BookingFacts.pick(facts.dates(), t.path("datum").asString(""));
            if (title == null || day.isEmpty()) {
                continue;
            }
            BookingDraft.Ticket ticket = new BookingDraft.Ticket(title, verbatim(text, t.path("ort").asString(""), 200), day.get(),
                    BookingFacts.pick(facts.times(), t.path("zeit").asString("")).orElse(null));
            if (!tickets.contains(ticket)) {
                tickets.add(ticket);
            }
        }
        BookingDraft.RentalCar car = null;
        JsonNode c = answer.path("mietwagen");
        Optional<LocalDate> pickup = BookingFacts.pick(facts.dates(), c.path("abholung_datum").asString(""));
        Optional<LocalDate> back = BookingFacts.pick(facts.dates(), c.path("rueckgabe_datum").asString(""));
        String company = verbatim(text, c.path("anbieter").asString(""), 80);
        String pickupPlace = verbatim(text, c.path("abholung_ort").asString(""), 120);
        if (pickup.isPresent() && back.isPresent() && !back.get().isBefore(pickup.get()) && (company != null || pickupPlace != null)) {
            String returnPlace = verbatim(text, c.path("rueckgabe_ort").asString(""), 120);
            car = new BookingDraft.RentalCar(company, pickupPlace, pickup.get(),
                    BookingFacts.pick(facts.times(), c.path("abholung_zeit").asString("")).orElse(null),
                    returnPlace == null ? pickupPlace : returnPlace, back.get(),
                    BookingFacts.pick(facts.times(), c.path("rueckgabe_zeit").asString("")).orElse(null));
        }
        // Was der Text selbst als Gesamtpreis beschriftet, geht vor; sonst die Wahl des Modells
        Optional<BookingFacts.Amount> total = facts.total()
                .or(() -> BookingFacts.pick(facts.amounts(), answer.path("gesamtpreis").asString("")));
        String reference = BookingFacts.pick(facts.references(), answer.path("buchungsnummer").asString(""))
                .orElse(facts.references().size() == 1 ? facts.references().get(0).value() : null);
        return new BookingDraft(flights, stay, total.map(BookingFacts.Amount::amount).orElse(null),
                total.map(BookingFacts.Amount::currency).orElse(null), reference, journeys, tickets, car);
    }

    /**
     * Zugnummer, die das Modell ausgelassen hat: die einzige des Textes bei nur einer Fahrt, sonst die aus der Zeile mit
     * Abfahrtsort und Abfahrtszeit.
     */
    private static String trainFor(BookingFacts facts, String from, LocalTime departure, int journeys) {
        if (journeys == 1 && facts.trains().size() == 1) {
            return facts.trains().get(0).value();
        }
        List<String> sameLine = facts.trains().stream()
                .filter(t -> t.context().toLowerCase(Locale.ROOT).contains(from.toLowerCase(Locale.ROOT)) && t.context().contains(departure.toString()))
                .map(BookingFacts.Fact::value).toList();
        return sameLine.size() == 1 ? sameLine.get(0) : null;
    }

    private static final java.util.regex.Pattern BUS = java.util.regex.Pattern.compile("(?iu)bus(?!iness|ines)|coach|autocar|pullman");
    private static final java.util.regex.Pattern RAIL = java.util.regex.Pattern.compile(
            "(?iu)(?<!\\p{L})(gleis|hbf|bahnhof|zug|zugbindung|bahn|deutsche bahn|train|gare|treno|binario|tren|vía|platform)(?!\\p{L})");

    /** „Bus“ nur, wenn der Text einen nennt; steht dort nur etwas von der Bahn, ist es ein Zug. */
    private static String mode(String mode, String text) {
        return "BUS".equals(mode) && !BUS.matcher(text).find() && RAIL.matcher(text).find() ? "TRAIN" : mode;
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
        return Optional.of(new BookingDraft(List.of(flight), null, facts.total().map(BookingFacts.Amount::amount).orElse(null),
                facts.total().map(BookingFacts.Amount::currency).orElse(null), reference));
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
