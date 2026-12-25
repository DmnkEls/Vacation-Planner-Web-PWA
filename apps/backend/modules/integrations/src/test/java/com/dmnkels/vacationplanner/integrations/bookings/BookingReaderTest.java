package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Das Modell liest, die Regeln prüfen (#114): Es bleibt nur, was im Beleg steht. */
class BookingReaderTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> AIRPORTS = Set.of("FRA", "LIS", "MUC", "DUS", "PMI", "PMA", "ACE");

    static final String HOTEL = """
            Booking.com – Ihre Buchung ist bestätigt
            Casa do Bairro
            Rua da Rosa 12, 1200-385 Lissabon
            Check-in: Sa, 20. Dezember 2026 (ab 15:00)
            Check-out: Sa, 27. Dezember 2026 (bis 11:00)
            Buchungsnummer: 4821.339.112
            Gesamtpreis € 912,00
            """;

    private static BookingFacts facts(String text) {
        return BookingFacts.of(text, BookingFactsTest.TODAY, AIRPORTS::contains);
    }

    private static BookingDraft accept(String text, String answer) {
        return BookingReader.accept(JSON.readTree(answer), text, facts(text), List.of());
    }

    private static BookingDraft acceptWithRows(String text, String answer) {
        return BookingReader.accept(JSON.readTree(answer), text, facts(text), FlightRows.of(text, BookingFactsTest.TODAY, AIRPORTS::contains));
    }

    @Test
    void uebernimmtUnterkunftNurMitBelegtenAngaben() {
        BookingDraft draft = accept(HOTEL, """
                {"unterkunft":[{"name":"Casa do Bairro","adresse":"Rua da Rosa 12, 1200-385 Lissabon, Portugal","anreise_datum":"2026-12-20",
                 "anreise_uhrzeit":"15:00","abreise_datum":"2026-12-27","abreise_uhrzeit":"11:00","telefon":"+351 999","email":"info@erfunden.pt"}],
                 "gesamtpreis":912.0,"buchungsnummer":"4821.339.112"}""");

        assertThat(draft.stay()).isEqualTo(new BookingDraft.Stay("Casa do Bairro", "Rua da Rosa 12, 1200-385 Lissabon", LocalDate.of(2026, 12, 20),
                LocalTime.of(15, 0), LocalDate.of(2026, 12, 27), LocalTime.of(11, 0), null, null));
        assertThat(draft.totalAmount()).isEqualByComparingTo("912.00");
        assertThat(draft.totalCurrency()).isEqualTo("EUR");
        assertThat(draft.reference()).isEqualTo("4821.339.112");
    }

    @Test
    void erfundenesFaelltWegLueckenBleibenSichtbar() {
        BookingDraft draft = accept(HOTEL, """
                {"unterkunft":[{"name":"Hotel Erfunden","adresse":null,"anreise_datum":"2026-12-20","anreise_uhrzeit":"14:00",
                 "abreise_datum":"2026-12-28","abreise_uhrzeit":null,"telefon":null,"email":null}],"gesamtpreis":999,"buchungsnummer":"ERFUNDEN1"}""");

        assertThat(draft.stay()).as("Name und Abreise fehlen sichtbar, die Uhrzeiten nennt der Beleg selbst")
                .isEqualTo(new BookingDraft.Stay(null, null, LocalDate.of(2026, 12, 20), LocalTime.of(15, 0), null, LocalTime.of(11, 0), null, null));
        assertThat(draft.totalAmount()).as("der beschriftete Gesamtpreis zählt").isEqualByComparingTo("912.00");
        assertThat(draft.reference()).isEqualTo("4821.339.112");
        assertThat(accept(HOTEL, """
                {"unterkunft":[{"name":"Hotel Erfunden","anreise_datum":"2026-12-24","abreise_datum":"2026-12-28"}]}""").stay()).isNull();
    }

    @Test
    void fluegeMitBerichtigtenNummern() {
        BookingDraft draft = accept(BookingFactsTest.FLIGHT_MAIL, """
                {"fluege":[
                  {"flugnummer":"LH 1173","von":"LIS","nach":"FRA","abflug_datum":"2026-12-27","abflug_uhrzeit":"12:45","ankunft_uhrzeit":"16:55"},
                  {"flugnummer":"LH1172","von":"Frankfurt (FRA)","nach":"Lissabon","abflug_datum":"2026-12-20","abflug_uhrzeit":"09:35","ankunft_uhrzeit":"11:50"},
                  {"flugnummer":"LH 1172","von":"FRA","nach":"LIS","abflug_datum":"2026-12-20","abflug_uhrzeit":"09:35","ankunft_uhrzeit":"11:50"}],
                 "buchungsnummer":"LH 1172"}""");

        assertThat(draft.flights()).containsExactly(
                new BookingDraft.Flight("LH 1172", "FRA", "LIS", LocalDate.of(2026, 12, 20), LocalTime.of(9, 35), null, LocalTime.of(11, 50)),
                new BookingDraft.Flight("LH 1173", "LIS", "FRA", LocalDate.of(2026, 12, 27), LocalTime.of(12, 45), null, LocalTime.of(16, 55)));
        assertThat(draft.reference()).as("eine Flugnummer ist keine Buchungsnummer").isEqualTo("X7K9PQ");
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 20));
    }

    /** Das Modell verwechselt Hin- und Rückflug; Zeile für Zeile gelesen stimmt es. */
    @Test
    void flugzeilenBerichtigenUndErgaenzenDasModell() {
        String text = "Buchung X7K9PQ\nHB 4410 03.06.2027 Düsseldorf (DUS) 06:15 – Palma (PMI) 08:35\nHB 4411 10.06.2027 Palma (PMI) 20:10 – Düsseldorf (DUS) 22:40";
        BookingDraft draft = acceptWithRows(text, """
                {"fluege":[{"flugnummer":"HB 4410","von":"DUS","nach":"PMI","abflug_datum":"2027-06-10","abflug_uhrzeit":"20:10","ankunft_uhrzeit":null}]}""");

        assertThat(draft.flights()).extracting(BookingDraft.Flight::number, BookingDraft.Flight::departureDate, BookingDraft.Flight::departureTime)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("HB 4410", LocalDate.of(2027, 6, 3), LocalTime.of(6, 15)),
                        org.assertj.core.groups.Tuple.tuple("HB 4411", LocalDate.of(2027, 6, 10), LocalTime.of(20, 10)));
    }

    @Test
    void uebernimmtFahrtenMitWoertlichenBahnhoefen() {
        BookingDraft draft = accept(BookingFactsTest.TRAIN_MAIL, """
                {"fahrten":[
                  {"art":"Bahn","nummer":"ICE 578","von":"München Hbf","nach":"Köln Hbf","abfahrt_datum":"2026-12-20","abfahrt_uhrzeit":"08:28","ankunft_datum":null,"ankunft_uhrzeit":"13:05"},
                  {"art":"Bahn","nummer":null,"von":"Köln Hbf","nach":"München Hbf","abfahrt_datum":"2026-12-27","abfahrt_uhrzeit":"14:54","ankunft_datum":"2026-12-20","ankunft_uhrzeit":"19:31"},
                  {"art":"Bahn","nummer":"ICE 999","von":"Berlin Hbf","nach":"Köln Hbf","abfahrt_datum":"2026-12-20","abfahrt_uhrzeit":"08:28","ankunft_datum":null,"ankunft_uhrzeit":"13:05"}],
                 "gesamtpreis":119.8}""");

        assertThat(draft.journeys()).containsExactly( // Berlin steht nicht im Text
                new BookingDraft.Journey("TRAIN", "ICE 578", "München Hbf", "Köln Hbf", LocalDate.of(2026, 12, 20), LocalTime.of(8, 28), null, LocalTime.of(13, 5)),
                new BookingDraft.Journey("TRAIN", "ICE 615", "Köln Hbf", "München Hbf", LocalDate.of(2026, 12, 27), LocalTime.of(14, 54), null, LocalTime.of(19, 31)));
        assertThat(draft.reference()).isEqualTo("7Q4K9P");
        assertThat(draft.lastDay()).isEqualTo(LocalDate.of(2026, 12, 27));
    }

    @Test
    void zugAlsFlugGelesenWirdZurFahrt() {
        BookingDraft draft = accept(BookingFactsTest.TRAIN_MAIL, """
                {"fluege":[{"flugnummer":"ICE 578","von":"München Hbf","nach":"Köln Hbf","abflug_datum":"2026-12-20","abflug_uhrzeit":"08:28","ankunft_uhrzeit":"13:05"}]}""");
        assertThat(draft.flights()).isEmpty();
        assertThat(draft.journeys()).extracting(BookingDraft.Journey::number).containsExactly("ICE 578");
    }

    /** qwen3.5 lieferte für diese Fahrkarte „Bus“ ohne Nummer. */
    @Test
    void zugnummerBestimmtDieArt() {
        String text = "Fahrkarte – Auftragsnummer 881204773\nFr, 11.06.2027\n"
                + "ICE 599  Mannheim Hbf ab 09:32 Gleis 3 – München Hbf an 12:27 Gleis 18\n";
        assertThat(journey(text, "Bus").mode()).isEqualTo("TRAIN");
        assertThat(journey(text, "Bus").number()).isEqualTo("ICE 599");
        assertThat(journey(text, "Fähre").mode()).isEqualTo("FERRY");
        assertThat(journey(text.replace("ICE 599", "Regionalzug"), "Bus").mode()).isEqualTo("TRAIN");
        assertThat(journey(text.replace("ICE 599", "Fernbus Linie K 41"), "Bus")).extracting(BookingDraft.Journey::mode, BookingDraft.Journey::number)
                .containsExactly("BUS", "K 41");
    }

    private static BookingDraft.Journey journey(String text, String mode) {
        return accept(text, """
                {"fahrten":[{"art":"%s","nummer":null,"von":"Mannheim Hbf","nach":"München Hbf","abfahrt_datum":"2027-06-11","abfahrt_uhrzeit":"09:32",
                 "ankunft_datum":null,"ankunft_uhrzeit":"12:27"}]}""".formatted(mode)).journeys().getFirst();
    }

    @Test
    void uebernimmtTicketsUndMietwagen() {
        String text = """
                GetYourGuide – Buchungsbestätigung
                Alhambra: Führung mit Nasridenpalästen
                Datum: 22.12.2026, 10:30
                Treffpunkt: Puerta de la Justicia, Granada
                Gesamtpreis 98,00 €

                Sixt – Reservierungsnummer 9912345678
                Abholung: Flughafen Málaga, 21.12.2026 12:00
                Rückgabe: Flughafen Málaga, 27.12.2026 09:00
                """;
        BookingDraft draft = accept(text, """
                {"tickets":[{"titel":"Alhambra: Führung mit Nasridenpalästen","ort":"Puerta de la Justicia, Granada","datum":"2026-12-22","uhrzeit":"10:30"},
                            {"titel":"Flamenco-Show erfunden","ort":null,"datum":"2026-12-22","uhrzeit":null},
                            {"titel":"Führung mit Nasridenpalästen","ort":null,"datum":"2026-12-22","uhrzeit":"10:30"}],
                 "mietwagen":[{"anbieter":"Sixt","abhol_ort":"Flughafen Málaga","abhol_datum":"2026-12-21","abhol_uhrzeit":"12:00",
                               "rueckgabe_ort":null,"rueckgabe_datum":"2026-12-27","rueckgabe_uhrzeit":"09:00"}]}""");

        assertThat(draft.tickets()).containsExactly(new BookingDraft.Ticket("Alhambra: Führung mit Nasridenpalästen", "Puerta de la Justicia, Granada",
                LocalDate.of(2026, 12, 22), LocalTime.of(10, 30)));
        assertThat(draft.car()).isEqualTo(new BookingDraft.RentalCar("Sixt", "Flughafen Málaga", LocalDate.of(2026, 12, 21), LocalTime.of(12, 0),
                "Flughafen Málaga", LocalDate.of(2026, 12, 27), LocalTime.of(9, 0)));
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 21));
    }

    @Test
    void eintrittskarteHeisstNachDemOrtUndFahrkarteIstKeinTicket() {
        String museum = "Eintrittskarte\nMuseum der Dinge\n14.05.2027, 11:00 Uhr\nBestellung 7F3K-21";
        assertThat(accept(museum, """
                {"tickets":[{"titel":"Eintrittskarte","ort":"Museum der Dinge","datum":"2027-05-14","uhrzeit":"11:00"}]}""").tickets())
                .extracting(BookingDraft.Ticket::title).containsExactly("Museum der Dinge");
        assertThat(accept(BookingFactsTest.TRAIN_MAIL, """
                {"fahrten":[{"art":"Bahn","nummer":"ICE 578","von":"München Hbf","nach":"Köln Hbf","abfahrt_datum":"2026-12-20","abfahrt_uhrzeit":"08:28","ankunft_uhrzeit":"13:05"}],
                 "tickets":[{"titel":"Fahrkarte","ort":null,"datum":"2026-12-20","uhrzeit":"08:28"}]}""").tickets()).isEmpty();
    }

    /** Häfen nacheinander sind keine Flüge oder Fähren, sondern eine Kreuzfahrt. */
    @Test
    void kreuzfahrtIstEineUnterkunft() {
        String text = """
                Reiseverlauf MS Beispiel
                So., 05.12.2027 Arrecife Abfahrt 22:00
                Mo., 06.12.2027 Santa Cruz (La Palma) Ankunft 08:00 Abfahrt 18:00
                Di., 07.12.2027 Seetag
                Mi., 08.12.2027 Arrecife Ankunft 07:00
                """;
        String ports = """
                "fluege":[{"flugnummer":null,"von":"ACE","nach":"PMA","abflug_datum":"2027-12-05","abflug_uhrzeit":"22:00","ankunft_uhrzeit":"08:00"}],
                "fahrten":[{"art":"Fähre","nummer":null,"von":"Arrecife","nach":"Santa Cruz (La Palma)","abfahrt_datum":"2027-12-05","abfahrt_uhrzeit":"22:00","ankunft_uhrzeit":"08:00"}]""";

        BookingDraft unnamed = accept(text, "{" + ports + "}");
        assertThat(unnamed.flights()).isEmpty();
        assertThat(unnamed.journeys()).isEmpty();
        assertThat(unnamed.stay()).isEqualTo(new BookingDraft.Stay("Kreuzfahrt", null, LocalDate.of(2027, 12, 5), LocalTime.of(22, 0),
                LocalDate.of(2027, 12, 8), LocalTime.of(7, 0), null, null));

        BookingDraft named = accept(text, "{" + ports + """
                ,"kreuzfahrt":[{"schiff":"MS Beispiel","starthafen":"Arrecife","beginn_datum":"2027-12-05","beginn_uhrzeit":"22:00","ende_datum":"2027-12-08","ende_uhrzeit":"07:00"}],
                "unterkunft":[{"name":"MS Beispiel","anreise_datum":"2027-12-05","abreise_datum":"2027-12-08"}]}""");
        assertThat(named.stay().name()).isEqualTo("MS Beispiel");
        assertThat(accept(text, """
                {"kreuzfahrt":[{"schiff":null,"starthafen":"Arrecife","beginn_datum":"2027-12-05","ende_datum":"2027-12-08"}]}""").stay().name())
                .isEqualTo("Kreuzfahrt ab Arrecife");
    }

    @Test
    void ohneModellGenuegenEindeutigeFluege() {
        String mail = "Flug FR 1234\nFRA 06:10 – LIS 08:25\n20.12.2026\nBooking reference: ABC123";
        BookingDraft draft = BookingReader.withoutModel(mail, facts(mail), List.of()).orElseThrow();
        assertThat(draft.flights()).containsExactly(
                new BookingDraft.Flight("FR 1234", "FRA", "LIS", LocalDate.of(2026, 12, 20), LocalTime.of(6, 10), null, LocalTime.of(8, 25)));
        assertThat(draft.reference()).isEqualTo("ABC123");

        String two = BookingFactsTest.FLIGHT_MAIL;
        assertThat(BookingReader.withoutModel(two, facts(two), List.of())).isEmpty();
        assertThat(BookingReader.withoutModel(two, facts(two), FlightRows.of(two, BookingFactsTest.TODAY, AIRPORTS::contains)).orElseThrow().flights()).hasSize(2);
    }

    @Test
    void schemaKenntAlleArtenUndErlaubtLuecken() {
        JsonNode schema = JSON.readTree(BookingReader.SCHEMA);
        assertThat(schema.path("required").toString()).contains("fluege", "fahrten", "unterkunft", "kreuzfahrt", "mietwagen", "tickets");
        assertThat(schema.path("properties").path("fahrten").path("items").path("properties").path("nummer").path("type").toString()).contains("null");
        schema.path("properties").forEach(p -> p.path("items").path("required").forEach(name ->
                assertThat(p.path("items").path("properties").has(name.asString())).as(name.asString()).isTrue()));
    }

    @Test
    void ausfallDesModellsIstKeinNichtErkannt() {
        BookingReader down = new BookingReader(llm(task -> {
            throw new LlmUnavailableException("Zeitlimit", null);
        }), JSON);

        assertThatThrownBy(() -> down.read(HOTEL, facts(HOTEL), List.of())).isInstanceOf(LlmUnavailableException.class);
        String flights = BookingFactsTest.FLIGHT_MAIL;
        assertThat(down.read(flights, facts(flights), FlightRows.of(flights, BookingFactsTest.TODAY, AIRPORTS::contains)).orElseThrow().flights())
                .as("was die Regeln lesen, geht auch ohne Modell").hasSize(2);
    }

    @Test
    void fragtMitDemAuszugUndGenugPlatzFuerDieAntwort() {
        String footer = "Allgemeine Geschäftsbedingungen zur Haftung und zum Datenschutz\n";
        List<TextUnderstanding.Task> asked = new java.util.ArrayList<>();
        new BookingReader(llm(task -> {
            asked.add(task);
            return Optional.of(JSON.readTree("{}"));
        }), JSON).read(HOTEL + footer + footer, facts(HOTEL), List.of());

        assertThat(asked).singleElement().satisfies(task -> {
            assertThat(task.prompt()).contains("Casa do Bairro").containsOnlyOnce(footer.strip());
            assertThat(task.maxTokens()).isEqualTo(BookingReader.MAX_ANSWER);
        });
    }

    private static TextUnderstanding llm(java.util.function.Function<TextUnderstanding.Task, Optional<JsonNode>> answer) {
        return new TextUnderstanding() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public Optional<JsonNode> structured(Task task) {
                return answer.apply(task);
            }

            @Override
            public Optional<JsonNode> structuredOrFail(Task task) {
                return answer.apply(task);
            }
        };
    }

    @Test
    void mietwagenStreckeIstKeineFahrt() {
        String text = "Booking reference: CR-5520\nPick-up: Faro Airport, 06 Sep 2027, 13:30\nDrop-off: Lagos Station, 13 Sep 2027, 10:00\nSupplier: Musterauto";
        BookingDraft draft = accept(text, """
                {"fahrten":[{"art":"Fähre","nummer":null,"von":"Faro Airport","nach":"Lagos Station","abfahrt_datum":"2027-09-06","abfahrt_uhrzeit":"13:30","ankunft_uhrzeit":"10:00"}],
                 "mietwagen":[{"anbieter":"Musterauto","abhol_ort":"Faro Airport","abhol_datum":"2027-09-06","abhol_uhrzeit":"13:30","rueckgabe_ort":"Lagos Station",
                  "rueckgabe_datum":"2027-09-13","rueckgabe_uhrzeit":"10:00"}]}""");
        assertThat(draft.journeys()).isEmpty();
        assertThat(draft.car().returnPlace()).isEqualTo("Lagos Station");
    }
}
