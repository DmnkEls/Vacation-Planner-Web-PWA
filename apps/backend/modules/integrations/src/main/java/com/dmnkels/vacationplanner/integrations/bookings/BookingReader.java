package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * Liest die Buchung aus dem Text (#114, ADR-0028): Das Sprachmodell liest die Werte je Buchungsart, danach prüft
 * {@link BookingEvidence} jeden einzelnen am Beleg. Ohne Sprachmodell gibt es nur den eindeutigen Fall eines einzelnen Flugs.
 */
@Component
public class BookingReader {

    static final int MAX_ANSWER = 1100;
    static final String SYSTEM = """
            Du liest Reisebuchungen aus einem Beleg. Erfinde nichts: Fehlt eine Angabe, nimm null, fehlt eine Leistung, eine \
            leere Liste. Namen, Orte und Nummern genau wie im Text. Datum als JJJJ-MM-TT, Uhrzeit als HH:MM.
            Nur gebuchte Leistungen. Werbung und Angebote zählen nicht, dann bleibt alles leer. Jede Flugstrecke ist ein eigener \
            Eintrag, auch Umstieg und Rückflug. von und nach beim Flug: der Flughafencode, wenn er im Text steht, sonst der Ort. \
            fahrten nur für Bahn, Fähre und Fernbus. Häfen einer Kreuzfahrt sind keine Fahrten. tickets sind Eintritt, Führung, \
            Aktivität oder Veranstaltung, keine Fahrkarten.""";

    /** Für den zweiten Blick ({@link #withActivities}). */
    static final String ACTIVITY = """
            Du liest eine gebuchte Aktivität aus einem Beleg: Eintritt, Führung, Tour, Kurs oder Veranstaltung. Erfinde nichts: Fehlt \
            eine Angabe, nimm null. Titel und Ort genau wie im Text. Datum als JJJJ-MM-TT, Beginn als HH:MM. Ist nichts gebucht, \
            bleibt tickets leer.""";
    static final int MAX_ACTIVITY = 500;

    static final String SCHEMA = """
            {"type":"object","additionalProperties":false,
             "required":["fluege","fahrten","unterkunft","kreuzfahrt","mietwagen","tickets","buchungsnummer","gesamtpreis"],
             "properties":{
              "fluege":{"type":"array","maxItems":8,"items":{"type":"object","additionalProperties":false,
               "required":["flugnummer","von","nach","abflug_datum","abflug_uhrzeit","ankunft_uhrzeit"],
               "properties":{"flugnummer":TEXT,"von":TEXT,"nach":TEXT,"abflug_datum":TEXT,"abflug_uhrzeit":TEXT,"ankunft_uhrzeit":TEXT}}},
              "fahrten":{"type":"array","maxItems":8,"items":{"type":"object","additionalProperties":false,
               "required":["art","nummer","von","nach","abfahrt_datum","abfahrt_uhrzeit","ankunft_datum","ankunft_uhrzeit"],
               "properties":{"art":{"type":"string","enum":["Bahn","Fähre","Bus"]},"nummer":TEXT,"von":TEXT,"nach":TEXT,"abfahrt_datum":TEXT,
                "abfahrt_uhrzeit":TEXT,"ankunft_datum":TEXT,"ankunft_uhrzeit":TEXT}}},
              "unterkunft":{"type":"array","maxItems":1,"items":{"type":"object","additionalProperties":false,
               "required":["name","adresse","anreise_datum","anreise_uhrzeit","abreise_datum","abreise_uhrzeit","telefon","email"],
               "properties":{"name":TEXT,"adresse":TEXT,"anreise_datum":TEXT,"anreise_uhrzeit":TEXT,"abreise_datum":TEXT,"abreise_uhrzeit":TEXT,
                "telefon":TEXT,"email":TEXT}}},
              "kreuzfahrt":{"type":"array","maxItems":1,"items":{"type":"object","additionalProperties":false,
               "required":["schiff","starthafen","beginn_datum","beginn_uhrzeit","ende_datum","ende_uhrzeit"],
               "properties":{"schiff":TEXT,"starthafen":TEXT,"beginn_datum":TEXT,"beginn_uhrzeit":TEXT,"ende_datum":TEXT,"ende_uhrzeit":TEXT}}},
              "mietwagen":{"type":"array","maxItems":1,"items":{"type":"object","additionalProperties":false,
               "required":["anbieter","abhol_ort","abhol_datum","abhol_uhrzeit","rueckgabe_ort","rueckgabe_datum","rueckgabe_uhrzeit"],
               "properties":{"anbieter":TEXT,"abhol_ort":TEXT,"abhol_datum":TEXT,"abhol_uhrzeit":TEXT,"rueckgabe_ort":TEXT,"rueckgabe_datum":TEXT,
                "rueckgabe_uhrzeit":TEXT}}},
              "tickets":{"type":"array","maxItems":6,"items":{"type":"object","additionalProperties":false,
               "required":["titel","ort","datum","uhrzeit"],"properties":{"titel":TEXT,"ort":TEXT,"datum":TEXT,"uhrzeit":TEXT}}},
              "buchungsnummer":TEXT,"gesamtpreis":{"type":["number","null"]}}}""".replace("TEXT", "{\"type\":[\"string\",\"null\"]}");

    private final TextUnderstanding llm;
    private final ObjectMapper json;
    private final JsonNode schema;
    private final JsonNode ticketSchema;

    public BookingReader(TextUnderstanding llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
        this.schema = json.readTree(SCHEMA);
        ObjectNode only = json.createObjectNode().put("type", "object").put("additionalProperties", false);
        only.putArray("required").add("tickets");
        only.putObject("properties").set("tickets", schema.path("properties").path("tickets"));
        this.ticketSchema = only;
    }

    /** @param flights was die Regeln schon als vollständige Flüge erkannt haben ({@link FlightRows}) */
    public Optional<BookingDraft> read(String text, BookingFacts facts, List<BookingDraft.Flight> flights) {
        LlmUnavailableException unavailable = null;
        if (llm.available()) {
            try {
                Optional<JsonNode> answer = llm.structuredOrFail(new TextUnderstanding.Task(SYSTEM, BookingExcerpt.of(text).text(), schema, MAX_ANSWER));
                Optional<BookingDraft> draft = answer.map(a -> withActivities(a, accept(a, text, facts, flights), text, facts, flights));
                if (draft.isPresent() && !draft.get().isEmpty()) {
                    return draft;
                }
            } catch (LlmUnavailableException e) {
                unavailable = e;
            }
        }
        Optional<BookingDraft> simple = withoutModel(text, facts, flights);
        if (unavailable != null && (simple.isEmpty() || simple.get().isEmpty())) {
            throw unavailable; // ohne Modell und ohne Flug-Muster: nicht „nicht erkannt“, sondern „nicht ausgewertet“
        }
        return simple;
    }

    /**
     * Zweiter Blick, wenn der erste nichts gebracht hat oder ein Termin der Reise ohne Eintrag bleibt: Neben Flug, Hotel und Fähre
     * übersieht das Modell Aktivitäten, gerade auf kurzen Bildschirmfotos. Nur danach gefragt, findet es sie. Den Beleg muss es
     * dafür noch einmal lesen, auf dem NAS mit einem Token je Sekunde – deshalb sind Anweisung und Auszug kurz.
     */
    private BookingDraft withActivities(JsonNode first, BookingDraft draft, String text, BookingFacts facts, List<BookingDraft.Flight> flights) {
        List<BookingDraftRules.OpenDay> open = BookingDraftRules.openDays(BookingDraftRules.withArrivalDates(draft.settledFlights()), text, facts);
        if (facts.dates().isEmpty() || !draft.isEmpty() && open.isEmpty()) {
            return draft;
        }
        String part = draft.isEmpty() ? text : around(open, text);
        Optional<JsonNode> second;
        try {
            second = llm.structuredOrFail(new TextUnderstanding.Task(ACTIVITY, BookingExcerpt.of(part, MAX_ACTIVITY).text(), ticketSchema, MAX_ANSWER / 2));
        } catch (LlmUnavailableException e) {
            if (draft.isEmpty()) {
                throw e;
            }
            return draft; // Flug und Hotel sind gelesen; den offenen Termin nennt die Prüfansicht
        }
        if (second.isEmpty()) {
            return draft;
        }
        ObjectNode both = json.createObjectNode().setAll((ObjectNode) first);
        ArrayNode tickets = both.putArray("tickets");
        first.path("tickets").forEach(tickets::add);
        second.get().path("tickets").forEach(t -> {
            if (draft.isEmpty() || open.stream().anyMatch(o -> o.date().toString().equals(value(t, "datum")))) {
                tickets.add(t);
            }
        });
        return accept(both, text, facts, flights);
    }

    /** Die offenen Termine mit je drei Zeilen davor und danach. */
    private static String around(List<BookingDraftRules.OpenDay> open, String text) {
        List<String> lines = text.lines().toList();
        return String.join("\n", IntStream.range(0, lines.size()).filter(i -> open.stream().anyMatch(o -> Math.abs(o.line() - i) <= 3)).mapToObj(lines::get).toList());
    }

    private static final Pattern BOAT_TRIP = Pattern.compile("(?iu)rundfahrt|bootsfahrt|bootstour|schiffstour|segelt[öo]rn|sonnenuntergangsfahrt|katamaran|catamaran|"
            + "croisi[èe]re|(?:boat|sailing) (?:trip|tour|ride)|(?:canal|river|sunset|harbou?r|dinner|catamaran|sightseeing) cruise|paseo en barco|crucero por|gita in barca|"
            + "passeio de barco|rondvaart");
    private static final Pattern FERRY = Pattern.compile("(?iu)f[äa]hr(?:e|en|ticket|schiff|hafen|verbindung|reederei|überfahrt)(?!\\p{Ll})|ferr(?:y|ies)|überfahrt|traghett|travers[ée]e|"
            + "(?<!\\p{L})crossing|transbordador|veerboot|(?<!\\p{L})lines?(?!\\p{L})");

    /** Eine Hafenrundfahrt ist ein Ausflug und keine Fahrt von A nach B. */
    private static boolean isBoatTrip(String text) {
        return BOAT_TRIP.matcher(text).find() && !FERRY.matcher(text).find();
    }

    /** Antwort prüfen: Es bleibt nur, was der Text belegt. */
    static BookingDraft accept(JsonNode answer, String text, BookingFacts facts, List<BookingDraft.Flight> rows) {
        BookingEvidence in = new BookingEvidence(text, facts);
        boolean cruise = StayHints.isCruise(text);
        List<BookingDraft.Flight> flights = new ArrayList<>();
        List<BookingDraft.Journey> journeys = new ArrayList<>();
        for (JsonNode f : answer.path("fluege")) {
            String from = value(f, "von");
            String to = value(f, "nach");
            LocalDate day = in.day(value(f, "abflug_datum"));
            LocalTime departure = in.time(value(f, "abflug_uhrzeit"));
            LocalTime arrival = in.time(value(f, "ankunft_uhrzeit"));
            String train = BookingFacts.trainNumber(value(f, "flugnummer"));
            if (train != null || STATION.matcher(from + " " + to).find()) {
                journey(journeys, "TRAIN", in.lineNumber(train), in.words(from, 120), in.words(to, 120), day, departure, null, arrival);
                continue;
            }
            String number = in.flightNumber(value(f, "flugnummer"));
            if (number == null) {
                number = onlyFlight(in, facts, departure, answer.path("fluege").size());
            }
            BookingDraft.Flight flight = new BookingDraft.Flight(number, in.airport(from), in.airport(to), day, departure, null, arrival);
            boolean placed = flight.from() != null || flight.to() != null;
            // Ein Hafen nach dem anderen ist kein Flug; und ein Flug ohne Tag oder ohne jeden Ort ist geraten
            if ((number != null || !cruise && placed) && (day != null || departure != null) && !twice(flights, flight)) {
                flights.add(flight);
            }
        }
        BookingDraft.RentalCar car = car(answer.path("mietwagen").path(0), in);
        for (JsonNode j : answer.path("fahrten")) {
            String mode = switch (value(j, "art") == null ? "" : value(j, "art")) {
                case "Bahn" -> "TRAIN";
                case "Fähre" -> "FERRY";
                default -> "BUS";
            };
            if ("FERRY".equals(mode) && (cruise || isBoatTrip(text))) {
                continue;
            }
            String number = "FERRY".equals(mode) ? null : in.lineNumber(value(j, "nummer"));
            LocalTime departure = in.time(value(j, "abfahrt_uhrzeit"));
            String from = in.words(value(j, "von"), 120);
            String to = in.words(value(j, "nach"), 120);
            if (car != null && same(from, car.pickupPlace()) && same(to, car.returnPlace())) {
                continue; // Abholung und Rückgabe des Mietwagens sind keine Fahrt
            }
            if (number == null && !"FERRY".equals(mode)) {
                number = trainFor(facts, from, departure, answer.path("fahrten").size());
            }
            if (number == null && "BUS".equals(mode)) {
                number = in.busLine();
            }
            journey(journeys, number != null && BookingFacts.trainNumber(number) != null ? "TRAIN" : mode(mode, text), number, from, to,
                    in.day(value(j, "abfahrt_datum")), departure, in.day(value(j, "ankunft_datum")), in.time(value(j, "ankunft_uhrzeit")));
        }
        withRows(flights, rows, cruise);
        flights.sort(Comparator.comparing((BookingDraft.Flight f) -> f.departureDate(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(BookingDraft.Flight::departureTime, Comparator.nullsLast(Comparator.naturalOrder())));
        // Wer fliegt, fährt nicht zur selben Zeit Bahn: Das Modell hat denselben Flug zweimal genannt
        journeys.removeIf(j -> j.departureTime() != null && flights.stream().anyMatch(f -> j.departureTime().equals(f.departureTime())
                && java.util.Objects.equals(j.departureDate(), f.departureDate())));
        BookingDraft.Stay stay = stay(answer.path("unterkunft").path(0), in);
        BookingDraft.Stay ship = cruise(answer.path("kreuzfahrt").path(0), in);
        if (cruise || stay == null) {
            stay = ship != null ? merge(ship, stay) : stay != null || !cruise || !flights.isEmpty() ? stay : cruiseByDates(text, facts);
        }
        List<BookingDraft.Ticket> tickets = tickets(answer.path("tickets"), in, !flights.isEmpty() || !journeys.isEmpty() || stay != null || car != null, journeys);
        BookingFacts.Amount total = in.total(answer.path("gesamtpreis").isNumber() ? answer.path("gesamtpreis").decimalValue() : null);
        List<String> numbers = new ArrayList<>();
        flights.stream().map(BookingDraft.Flight::number).filter(n -> n != null).forEach(numbers::add);
        journeys.stream().map(BookingDraft.Journey::number).filter(n -> n != null).forEach(numbers::add);
        return new BookingDraft(flights, stay, total == null ? null : total.amount(), total == null ? null : total.currency(),
                in.reference(value(answer, "buchungsnummer"), numbers), journeys, tickets, car);
    }

    /**
     * Zwei Leser, ein Ergebnis: Was die Regeln Zeile für Zeile gelesen haben, füllt Lücken des Modells und berichtigt Tag und
     * Zeiten, wenn es Hin- und Rückflug verwechselt. Flüge, die es übersehen hat, kommen dazu.
     */
    private static void withRows(List<BookingDraft.Flight> flights, List<BookingDraft.Flight> rows, boolean cruise) {
        for (BookingDraft.Flight row : rows) {
            if (cruise && row.number() == null) {
                continue;
            }
            int at = -1;
            for (int i = 0; i < flights.size(); i++) {
                BookingDraft.Flight f = flights.get(i);
                boolean sameNumber = row.number() != null && row.number().equals(f.number());
                boolean sameWay = row.from().equals(f.from()) && row.to().equals(f.to());
                boolean other = f.from() != null && f.to() != null && !sameWay;
                if (sameNumber && !other || sameWay && (f.number() == null || row.number() == null)) {
                    at = i;
                    break;
                }
            }
            if (at < 0) {
                flights.add(row);
            } else {
                flights.set(at, new BookingDraft.Flight(first(flights.get(at).number(), row.number()), row.from(), row.to(), row.departureDate(),
                        row.departureTime(), row.arrivalDate(), row.arrivalTime()));
            }
        }
    }

    private static String value(JsonNode node, String field) {
        JsonNode v = node.path(field);
        String text = v.isString() ? v.asString().strip() : null;
        return text == null || text.isEmpty() || text.equalsIgnoreCase("null") ? null : text;
    }

    private static boolean same(String a, String b) {
        return a != null && BookingEvidence.squeeze(a).equals(BookingEvidence.squeeze(b));
    }

    private static boolean twice(List<BookingDraft.Flight> flights, BookingDraft.Flight f) {
        return flights.stream().anyMatch(o -> o.equals(f) || f.number() != null && f.number().equals(o.number())
                && java.util.Objects.equals(o.departureDate(), f.departureDate()));
    }

    private static void journey(List<BookingDraft.Journey> journeys, String mode, String number, String from, String to, LocalDate day,
                                LocalTime departure, LocalDate arrivalDay, LocalTime arrival) {
        if (from == null || to == null || from.equalsIgnoreCase(to) || day == null && departure == null
                || journeys.stream().anyMatch(o -> o.from().equals(from) && o.to().equals(to) && java.util.Objects.equals(o.departureDate(), day)
                && java.util.Objects.equals(o.departureTime(), departure))) {
            return;
        }
        // Eine Ankunft vor der Abfahrt ist verlesen; ohne Datum rechnet der Import sie aus den Uhrzeiten
        LocalDate arrives = arrivalDay == null || day == null || arrivalDay.isBefore(day) || arrivalDay.isAfter(day.plusDays(3)) ? null : arrivalDay;
        journeys.add(new BookingDraft.Journey(mode, number, from, to, day, departure, arrives, arrival));
    }

    private static BookingDraft.Stay stay(JsonNode s, BookingEvidence in) {
        String name = in.words(value(s, "name"), 120);
        LocalDate from = in.day(value(s, "anreise_datum"));
        LocalDate to = in.day(value(s, "abreise_datum"));
        if (from == null && (to == null || name == null)) {
            return null;
        }
        if (from == null) {
            from = in.arrivalBefore(to);
        }
        if (from != null && to != null && !to.isAfter(from)) {
            to = null;
        }
        String email = in.words(value(s, "email"), 120);
        return new BookingDraft.Stay(name, in.words(value(s, "adresse"), 200), from, first(in.time(value(s, "anreise_uhrzeit")), in.checkIn()), to,
                first(in.time(value(s, "abreise_uhrzeit")), in.checkOut()), in.words(value(s, "telefon"), 40),
                email != null && email.matches("[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}") ? email : null);
    }

    /** Eine Kreuzfahrt steht in der Reise als Unterkunft: das Schiff vom ersten bis zum letzten Tag. */
    private static BookingDraft.Stay cruise(JsonNode c, BookingEvidence in) {
        LocalDate from = in.day(value(c, "beginn_datum"));
        LocalDate to = in.day(value(c, "ende_datum"));
        if (from == null) {
            return null;
        }
        String ship = in.words(value(c, "schiff"), 120);
        String port = in.words(value(c, "starthafen"), 120);
        return new BookingDraft.Stay(ship != null ? ship : port != null ? CRUISE_FROM + port : "Kreuzfahrt", null, from,
                in.time(value(c, "beginn_uhrzeit")), to != null && to.isAfter(from) ? to : null, in.time(value(c, "ende_uhrzeit")), null, null);
    }

    static final String CRUISE_FROM = "Kreuzfahrt ab ";

    /** Dieselbe Kreuzfahrt, einmal als Schiff und einmal als Unterkunft gelesen: Lücken der einen füllt die andere. */
    private static BookingDraft.Stay merge(BookingDraft.Stay ship, BookingDraft.Stay stay) {
        if (stay == null || !ship.checkInDate().equals(stay.checkInDate())) {
            return ship;
        }
        return new BookingDraft.Stay(ship.name(), stay.address(), ship.checkInDate(), first(ship.checkInTime(), stay.checkInTime()),
                first(ship.checkOutDate(), stay.checkOutDate()), first(ship.checkOutTime(), stay.checkOutTime()), stay.phone(), stay.email());
    }

    private static <T> T first(T a, T b) {
        return a != null ? a : b;
    }

    /** Reiseverlauf einer Kreuzfahrt ohne weitere Angaben: vom ersten bis zum letzten Tag, der im Beleg steht. */
    private static BookingDraft.Stay cruiseByDates(String text, BookingFacts facts) {
        List<LocalDate> days = facts.dates().stream().map(BookingFacts.Fact::value).distinct().sorted().toList();
        if (days.size() < 3 || days.getFirst().plusDays(60).isBefore(days.getLast())) {
            return null;
        }
        // Am ersten Tag zählt die Abfahrt (die letzte Zeit), am letzten die Ankunft (die erste)
        List<LocalTime> firstDay = timesOn(text, facts, days.getFirst());
        List<LocalTime> lastDay = timesOn(text, facts, days.getLast());
        return new BookingDraft.Stay("Kreuzfahrt", null, days.getFirst(), firstDay.isEmpty() ? null : firstDay.getLast(), days.getLast(),
                lastDay.isEmpty() ? null : lastDay.getFirst(), null, null);
    }

    /** Uhrzeiten von der ersten Zeile mit diesem Tag bis zur Zeile mit dem nächsten. */
    private static List<LocalTime> timesOn(String text, BookingFacts facts, LocalDate day) {
        List<LocalTime> times = new ArrayList<>();
        boolean on = false;
        for (String raw : text.split("\\R")) {
            String line = BookingFacts.context(raw, 0);
            List<LocalDate> days = facts.dates().stream().filter(d -> d.context().equals(line)).map(BookingFacts.Fact::value).toList();
            on = days.isEmpty() ? on : days.contains(day);
            if (on) {
                facts.times().stream().filter(t -> t.context().equals(line)).map(BookingFacts.Fact::value).filter(t -> !times.contains(t)).forEach(times::add);
            }
        }
        return times;
    }

    private static BookingDraft.RentalCar car(JsonNode c, BookingEvidence in) {
        LocalDate pickup = in.day(value(c, "abhol_datum"));
        LocalDate back = in.day(value(c, "rueckgabe_datum"));
        String company = in.words(value(c, "anbieter"), 80);
        String from = in.words(value(c, "abhol_ort"), 120);
        if (pickup == null || company == null && from == null) {
            return null;
        }
        String to = in.words(value(c, "rueckgabe_ort"), 120);
        return new BookingDraft.RentalCar(company, from, pickup, in.time(value(c, "abhol_uhrzeit")), to == null ? from : to,
                back != null && back.isBefore(pickup) ? null : back, in.time(value(c, "rueckgabe_uhrzeit")));
    }

    /** „Eintrittskarte“ sagt nicht, wofür. */
    private static final Pattern GENERIC_TITLE = Pattern.compile("(?iu)(?:ihre?|deine?|your)?\\s*(?:online|e|digitale[ns]?|mobile[ns]?)?[ -]?(?:eintritts?karten?|eintritt|tickets?|fahrkarten?|fahrscheine?|"
            + "voucher|gutschein|buchung|booking|admission|entry|entrada|billet|bestätigung|boarding ?pass|bordkarten?|sitzplatz.*|.*sparpreis.*|transfer.*)");

    private static List<BookingDraft.Ticket> tickets(JsonNode list, BookingEvidence in, boolean partOfTrip, List<BookingDraft.Journey> journeys) {
        List<BookingDraft.Ticket> tickets = new ArrayList<>();
        for (JsonNode t : list) {
            String title = in.words(value(t, "titel"), 120);
            String place = in.words(value(t, "ort"), 200);
            LocalDate day = in.day(value(t, "datum"));
            LocalTime time = in.start(in.time(value(t, "uhrzeit")));
            boolean generic = title == null || GENERIC_TITLE.matcher(title).matches();
            if (generic && !partOfTrip && place != null) {
                title = place;
                generic = false;
            }
            String shown = title;
            if (generic || day == null
                    // die Fahrkarte zur Fahrt ist kein zweiter Eintrag, und zur selben Zeit ist man nur an einem Ort
                    || journeys.stream().anyMatch(j -> shown.contains(j.from()) || shown.contains(j.to()))
                    || tickets.stream().anyMatch(o -> o.date().equals(day) && java.util.Objects.equals(o.time(), time))) {
                continue;
            }
            tickets.add(new BookingDraft.Ticket(title, place, day, time));
        }
        return tickets;
    }

    /** Flugnummer, die das Modell ausgelassen hat: die einzige des Textes, sonst die aus der Zeile mit der Abflugzeit. */
    private static String onlyFlight(BookingEvidence in, BookingFacts facts, LocalTime departure, int flights) {
        if (flights == 1 && facts.flights().size() == 1) {
            return facts.flights().getFirst().value();
        }
        List<String> lines = in.linesWith(departure).stream().map(BookingEvidence::squeeze).toList();
        List<String> sameLine = facts.flights().stream().map(BookingFacts.Fact::value)
                .filter(n -> lines.stream().anyMatch(l -> l.contains(BookingEvidence.squeeze(n)))).toList();
        return sameLine.size() == 1 ? sameLine.getFirst() : null;
    }

    /**
     * Zugnummer, die das Modell ausgelassen hat: die einzige des Textes bei nur einer Fahrt, sonst die aus der Zeile mit
     * Abfahrtsort und Abfahrtszeit.
     */
    private static String trainFor(BookingFacts facts, String from, LocalTime departure, int journeys) {
        if (journeys == 1 && facts.trains().size() == 1) {
            return facts.trains().getFirst().value();
        }
        if (from == null || departure == null) {
            return null;
        }
        List<String> sameLine = facts.trains().stream()
                .filter(t -> BookingEvidence.squeeze(t.context()).contains(BookingEvidence.squeeze(from)) && t.context().contains(departure.toString()))
                .map(BookingFacts.Fact::value).toList();
        return sameLine.size() == 1 ? sameLine.getFirst() : null;
    }

    private static final Pattern STATION = Pattern.compile("(?iu)(?<!\\p{L})(?:hbf|hauptbahnhof|bahnhof|bf|busbahnhof|zob|gare|stazione|estaci[óo]n)(?!\\p{L})");
    private static final Pattern BUS = Pattern.compile("(?iu)bus(?!iness|ines)|coach|autocar|pullman");
    private static final Pattern RAIL = Pattern.compile(
            "(?iu)(?<!\\p{L})(gleis|hbf|bahnhof|zug|zugbindung|bahn|deutsche bahn|train|gare|treno|binario|tren|vía|platform)(?!\\p{L})");

    /** „Bus“ nur, wenn der Text einen nennt; steht dort nur etwas von der Bahn, ist es ein Zug. */
    private static String mode(String mode, String text) {
        return "BUS".equals(mode) && !BUS.matcher(text).find() && RAIL.matcher(text).find() ? "TRAIN" : mode;
    }

    /** Ohne Sprachmodell: die Flüge der Regeln, sonst der eindeutige Fall mit einer Flugnummer, zwei Flughäfen und zwei Uhrzeiten. */
    static Optional<BookingDraft> withoutModel(String text, BookingFacts facts, List<BookingDraft.Flight> rows) {
        List<BookingDraft.Flight> flights = rows.stream().filter(f -> f.number() != null || !StayHints.isCruise(text)).toList();
        if (flights.isEmpty()) {
            if (facts.flights().size() != 1 || facts.airports().size() != 2 || facts.times().size() < 2 || facts.dates().isEmpty()) {
                return Optional.empty();
            }
            flights = List.of(new BookingDraft.Flight(facts.flights().getFirst().value(), facts.airports().get(0).value(), facts.airports().get(1).value(),
                    facts.dates().getFirst().value(), facts.times().get(0).value(), null, facts.times().get(1).value()));
        }
        BigDecimal amount = facts.total().map(BookingFacts.Amount::amount).orElse(null);
        List<String> numbers = flights.stream().map(BookingDraft.Flight::number).filter(n -> n != null).toList();
        return Optional.of(new BookingDraft(flights, null, amount, facts.total().map(BookingFacts.Amount::currency).orElse(null),
                new BookingEvidence(text, facts).reference(null, numbers)));
    }
}
