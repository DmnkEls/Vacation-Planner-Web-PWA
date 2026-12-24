package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Prüfregeln der Zuordnung (#114): nur Kennungen aus den Listen, Namen wörtlich aus dem Text. */
class BookingReaderTest {

    static final String HOTEL = """
            Booking.com – Ihre Buchung ist bestätigt
            Casa do Bairro
            Rua da Rosa 12, 1200-385 Lissabon
            Check-in: Sa, 20. Dezember 2026 (ab 15:00)
            Check-out: Sa, 27. Dezember 2026 (bis 11:00)
            Buchungsnummer: 4821.339.112
            Gesamtpreis € 912,00
            """;

    @Test
    void uebernimmtUnterkunftNurMitWoertlichemNamen() {
        BookingFacts facts = BookingFacts.of(HOTEL, BookingFactsTest.TODAY, c -> false);
        var json = JsonMapper.builder().build();
        var answer = json.readTree("""
                {"fluege":[],"unterkunft":{"name":"Casa do Bairro","adresse":"Rua da Rosa 12, 1200-385 Lissabon",
                 "checkin_datum":"D1","checkin_zeit":"T1","checkout_datum":"D2","checkout_zeit":"T2",
                 "telefon":"+351 999","email":"info@erfunden.pt"},"gesamtpreis":"A1","buchungsnummer":""}
                """);
        BookingDraft draft = BookingReader.accept(answer, HOTEL, facts);

        assertThat(draft.stay().name()).isEqualTo("Casa do Bairro");
        assertThat(draft.stay().address()).isEqualTo("Rua da Rosa 12, 1200-385 Lissabon");
        assertThat(draft.stay().checkInDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(draft.stay().checkInTime()).isEqualTo(LocalTime.of(15, 0));
        assertThat(draft.stay().phone()).isNull(); // steht nicht im Text
        assertThat(draft.stay().email()).isNull();
        assertThat(draft.totalAmount()).isEqualByComparingTo("912.00");

        var invented = json.readTree("""
                {"fluege":[],"unterkunft":{"name":"Hotel Erfunden","adresse":"","checkin_datum":"D1","checkin_zeit":"",
                 "checkout_datum":"D2","checkout_zeit":"","telefon":"","email":""},"gesamtpreis":"A9","buchungsnummer":""}
                """);
        BookingDraft none = BookingReader.accept(invented, HOTEL, facts);
        assertThat(none.stay()).isNull();
        assertThat(none.totalAmount()).as("unbekannte Kennung: der beschriftete Gesamtpreis zählt").isEqualByComparingTo("912.00");
        String unlabelled = HOTEL.replace("Gesamtpreis", "Betrag");
        assertThat(BookingReader.accept(invented, unlabelled, BookingFacts.of(unlabelled, BookingFactsTest.TODAY, c -> false)).totalAmount()).isNull();
    }

    @Test
    void fluegeBrauchenGueltigeKennungen() {
        BookingFacts facts = BookingFacts.of(BookingFactsTest.FLIGHT_MAIL, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        var answer = JsonMapper.builder().build().readTree("""
                {"fluege":[
                  {"flug":"F1","von":"P1","nach":"P2","abflug_datum":"D1","abflug_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"},
                  {"flug":"F2","von":"P2","nach":"P1","abflug_datum":"D2","abflug_zeit":"T3","ankunft_datum":"D2","ankunft_zeit":"T4"},
                  {"flug":"F9","von":"P1","nach":"P1","abflug_datum":"D1","abflug_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"}],
                 "unterkunft":{"name":"","adresse":"","checkin_datum":"","checkin_zeit":"","checkout_datum":"","checkout_zeit":"","telefon":"","email":""},
                 "gesamtpreis":"A1","buchungsnummer":"R1"}
                """);
        BookingDraft draft = BookingReader.accept(answer, BookingFactsTest.FLIGHT_MAIL, facts);

        assertThat(draft.flights()).hasSize(2);
        assertThat(draft.flights().get(0).number()).isEqualTo("LH 1172");
        assertThat(draft.flights().get(1).from()).isEqualTo("LIS");
        assertThat(draft.reference()).isEqualTo("X7K9PQ");
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 20));
    }

    @Test
    void ohneModellNurDerEindeutigeEinzelflug() {
        String mail = "Flug FR 1234\nFRA 06:10 – LIS 08:25\n20.12.2026\nBooking reference: ABC123";
        BookingFacts facts = BookingFacts.of(mail, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        BookingDraft draft = BookingReader.simpleFlight(facts).orElseThrow();
        assertThat(draft.flights().get(0).from()).isEqualTo("FRA");
        assertThat(draft.flights().get(0).departureTime()).isEqualTo(LocalTime.of(6, 10));

        BookingFacts two = BookingFacts.of(BookingFactsTest.FLIGHT_MAIL, BookingFactsTest.TODAY, BookingFactsTest.AIRPORTS::contains);
        assertThat(BookingReader.simpleFlight(two)).isEmpty();
    }

    @Test
    void uebernimmtFahrtenMitWoertlichenBahnhoefen() {
        String text = BookingFactsTest.TRAIN_MAIL;
        BookingFacts facts = BookingFacts.of(text, BookingFactsTest.TODAY, c -> false);
        var answer = JsonMapper.builder().build().readTree("""
                {"fluege":[],"fahrten":[
                  {"art":"TRAIN","nummer":"Z1","von":"München Hbf","nach":"Köln Hbf","abfahrt_datum":"D1","abfahrt_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"},
                  {"art":"TRAIN","nummer":"Z2","von":"Köln Hbf","nach":"München Hbf","abfahrt_datum":"D2","abfahrt_zeit":"T3","ankunft_datum":"D2","ankunft_zeit":"T4"},
                  {"art":"TRAIN","nummer":"Z9","von":"Berlin Hbf","nach":"Köln Hbf","abfahrt_datum":"D1","abfahrt_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"},
                  {"art":"PLANE","nummer":"","von":"München Hbf","nach":"Köln Hbf","abfahrt_datum":"D1","abfahrt_zeit":"T1","ankunft_datum":"","ankunft_zeit":"T2"}],
                 "unterkunft":{"name":"","adresse":"","checkin_datum":"","checkin_zeit":"","checkout_datum":"","checkout_zeit":"","telefon":"","email":""},
                 "tickets":[],"mietwagen":{"anbieter":"","abholung_ort":"","abholung_datum":"","abholung_zeit":"","rueckgabe_ort":"","rueckgabe_datum":"","rueckgabe_zeit":""},
                 "gesamtpreis":"A1","buchungsnummer":""}
                """);
        BookingDraft draft = BookingReader.accept(answer, text, facts);

        assertThat(draft.journeys()).hasSize(2); // Berlin steht nicht im Text, PLANE ist keine Art
        assertThat(draft.journeys().get(0).number()).isEqualTo("ICE 578");
        assertThat(draft.journeys().get(0).from()).isEqualTo("München Hbf");
        assertThat(draft.journeys().get(0).departureTime()).isEqualTo(LocalTime.of(8, 28));
        assertThat(draft.journeys().get(1).arrivalTime()).isEqualTo(LocalTime.of(19, 31));
        assertThat(draft.reference()).isEqualTo("7Q4K9P");
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(draft.lastDay()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(draft.isEmpty()).isFalse();
    }

    /** qwen3.5 lieferte für diese Fahrkarte „BUS“ ohne Nummer. */
    @Test
    void zugnummerBestimmtDieArt() {
        String text = "Fahrkarte – Auftragsnummer 881204773\nFr, 11.06.2027\n"
                + "ICE 599  Mannheim Hbf ab 09:32 Gleis 3 – München Hbf an 12:27 Gleis 18\n";
        assertThat(journey(text, "BUS").mode()).isEqualTo("TRAIN");
        assertThat(journey(text, "BUS").number()).isEqualTo("ICE 599");
        assertThat(journey(text, "FERRY").mode()).isEqualTo("FERRY");
        assertThat(journey(text.replace("ICE 599", "Regionalzug"), "BUS").mode()).isEqualTo("TRAIN");
        assertThat(journey(text.replace("ICE 599", "FlixBus"), "BUS").mode()).isEqualTo("BUS");
    }

    private static BookingDraft.Journey journey(String text, String mode) {
        var answer = JsonMapper.builder().build().readTree("""
                {"fahrten":[{"art":"%s","nummer":"","von":"Mannheim Hbf","nach":"München Hbf","abfahrt_datum":"D1","abfahrt_zeit":"T1",
                 "ankunft_datum":"","ankunft_zeit":"T2"}]}""".formatted(mode));
        return BookingReader.accept(answer, text, BookingFacts.of(text, BookingFactsTest.TODAY, c -> false)).journeys().get(0);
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
        BookingFacts facts = BookingFacts.of(text, BookingFactsTest.TODAY, c -> false);
        var answer = JsonMapper.builder().build().readTree("""
                {"fluege":[],"fahrten":[],
                 "unterkunft":{"name":"","adresse":"","checkin_datum":"","checkin_zeit":"","checkout_datum":"","checkout_zeit":"","telefon":"","email":""},
                 "tickets":[{"titel":"Alhambra: Führung mit Nasridenpalästen","ort":"Puerta de la Justicia, Granada","datum":"D1","zeit":"T1"},
                            {"titel":"Flamenco-Show erfunden","ort":"","datum":"D1","zeit":""}],
                 "mietwagen":{"anbieter":"Sixt","abholung_ort":"Flughafen Málaga","abholung_datum":"D2","abholung_zeit":"T2",
                              "rueckgabe_ort":"","rueckgabe_datum":"D3","rueckgabe_zeit":"T3"},
                 "gesamtpreis":"A1","buchungsnummer":""}
                """);
        BookingDraft draft = BookingReader.accept(answer, text, facts);

        assertThat(draft.tickets()).hasSize(1);
        assertThat(draft.tickets().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(draft.tickets().get(0).time()).isEqualTo(LocalTime.of(10, 30));
        assertThat(draft.car().company()).isEqualTo("Sixt");
        assertThat(draft.car().returnPlace()).isEqualTo("Flughafen Málaga"); // leer → wie Abholung
        assertThat(draft.car().returnDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(draft.firstDay()).isEqualTo(LocalDate.of(2026, 12, 21));
    }

    @Test
    void schemaKenntAlleArten() {
        BookingFacts facts = BookingFacts.of(BookingFactsTest.TRAIN_MAIL, BookingFactsTest.TODAY, c -> false);
        var schema = new BookingReader(null, JsonMapper.builder().build()).schema(facts);
        assertThat(schema.path("required").toString()).contains("fahrten", "tickets", "mietwagen");
        assertThat(schema.path("properties").path("fahrten").path("items").path("properties").path("nummer").path("enum").toString())
                .contains("Z1", "Z2");
    }

    /** Einträge ohne Tag, Zeit oder Ort verwirft accept – das Modell soll sie gar nicht erst leer liefern dürfen. */
    @Test
    void pflichtwerteDuerfenNichtLeerSein() {
        var reader = new BookingReader(null, JsonMapper.builder().build());
        var train = reader.schema(BookingFacts.of(BookingFactsTest.TRAIN_MAIL, BookingFactsTest.TODAY, c -> false)).path("properties");
        var journey = train.path("fahrten").path("items").path("properties");
        assertThat(journey.path("abfahrt_datum").path("enum").toString()).contains("D1").doesNotContain("\"\"");
        assertThat(journey.path("abfahrt_zeit").path("enum").toString()).contains("T1").doesNotContain("\"\"");
        assertThat(journey.path("von").path("minLength").asInt()).isEqualTo(2);
        assertThat(journey.path("nummer").path("enum").toString()).contains("\"\""); // Nummer darf fehlen
        assertThat(train.path("fluege").path("maxItems").asInt()).isZero(); // ohne Flughäfen kein Flug

        var empty = reader.schema(BookingFacts.of("Danke für Ihre Nachricht.", BookingFactsTest.TODAY, c -> false)).path("properties");
        assertThat(empty.path("fahrten").path("maxItems").asInt()).isZero();
        assertThat(empty.path("tickets").path("maxItems").asInt()).isZero();
    }

    @Test
    void ausfallDesModellsIstKeinNichtErkannt() {
        var down = new com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding() {
            @Override public boolean available() { return true; }
            @Override public java.util.Optional<tools.jackson.databind.JsonNode> structured(Task task) { return java.util.Optional.empty(); }
            @Override public java.util.Optional<tools.jackson.databind.JsonNode> structuredOrFail(Task task) {
                throw new com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException("Zeitlimit", null);
            }
        };
        BookingReader reader = new BookingReader(down, JsonMapper.builder().build());
        BookingFacts facts = BookingFacts.of(HOTEL, BookingFactsTest.TODAY, c -> false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reader.read(HOTEL, facts))
                .isInstanceOf(com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException.class);
    }
}
