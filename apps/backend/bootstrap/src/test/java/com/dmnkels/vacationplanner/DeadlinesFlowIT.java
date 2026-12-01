package com.dmnkels.vacationplanner;

import com.dmnkels.vacationplanner.deadlines.application.DeadlineReminderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fristenliste (#22): sammelt Zahlungen, Unterkunfts- und Boarding-Termine je Reise nach Datum sortiert mit Stand
 * offen/erledigt/verpasst, über alle Reisen, mit Häkchen und Erinnerungs-Abständen; eine Quelländerung ändert die
 * Frist, eine fällige Erinnerung landet im Benachrichtigungskanal, das Löschen der Reise räumt auf. Fehler kommen als
 * ProblemDetail (ADR-0011).
 */
@Testcontainers
@SpringBootTest
class DeadlinesFlowIT {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("vacation")
            .withUsername("vacation")
            .withPassword("vacation");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        // der Erinnerungslauf wird hier gezielt aufgerufen, nicht vom Start
        registry.add("app.deadlines.reminder-on-startup", () -> "false");
    }

    @Autowired
    DeadlineReminderService reminders;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WebApplicationContext ctx;

    @Autowired
    Clock clock;

    /** Reines JSON-Lesen von Antworten; ohne Web-Umgebung stellt der Kontext keinen Mapper bereit. */
    private static final ObjectMapper JSON = new ObjectMapper();

    MockMvc mvc;

    /** „heute“ aus der Uhr der Anwendung – danach richten sich die Stände. */
    private LocalDate today;

    private final UUID owner = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt()) korrekt authentifiziert.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
        today = LocalDate.now(clock);
    }

    /** Zahlungen, gebuchte Unterkunft und Flüge – nach Datum sortiert, bezahlte Zahlungen als erledigt.
     *  An- und Restzahlung der Unterkunft stehen nicht dabei: Zahlungen kommen nur aus dem Budget (Review zu PR #56). */
    @Test
    void listeJeReiseSammeltAlleQuellenNachDatumSortiert() throws Exception {
        String id = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                + payment(today.minusDays(7), "300") + "," + payment(today.plusDays(5), "300") + ","
                + payment(today.plusDays(40), "1200") + "]"), 0);
        bookAccommodation(owner, id, today);
        String flight = createFlight(owner, id, today.plusDays(28));

        JsonNode list = json(mvc.perform(get("/api/v1/trips/" + id + "/deadlines").with(as(owner)))
                .andExpect(status().isOk()));

        assertThat(list.get("today").asText()).isEqualTo(today.toString());
        assertThat(list.get("reminderDays")).hasSize(2); // Standard 7 und 2
        assertThat(list.get("deadlines")).extracting(d -> LocalDate.parse(d.get("dueOn").asText()), d -> d.get("kind").asText(),
                        d -> d.get("title").asText(), d -> d.get("status").asText(), d -> text(d, "doneOn"))
                .containsExactly(
                        tuple(today.minusDays(7), "BUDGET_PAYMENT", "Hotel", "MISSED", null),
                        tuple(today.plusDays(5), "BUDGET_PAYMENT", "Hotel", "OPEN", null),
                        tuple(today.plusDays(10), "ACCOMMODATION_CANCELLATION", "Hotel Colombo", "OPEN", null),
                        tuple(today.plusDays(28), "ROUTE_BOARDING", "Flug HAM → FCO (FR 1234)", "OPEN", null),
                        tuple(today.plusDays(30), "ACCOMMODATION_CHECKIN", "Hotel Colombo", "OPEN", null),
                        tuple(today.plusDays(40), "BUDGET_PAYMENT", "Hotel", "OPEN", null));
        assertThat(list.get("deadlines").get(0).get("doneOn").isNull()).isTrue(); // verpasst = nicht erledigt
        assertThat(list.get("deadlines")).hasSize(6);
        JsonNode cancellation = list.get("deadlines").get(2);
        assertThat(new BigDecimal(cancellation.get("amountInTripCurrency").asText())).isEqualByComparingTo("1200.00");
        assertThat(list.get("deadlines").get(3).get("referenceId").asText()).isEqualTo(flight);
        assertThat(list.get("deadlines").get(3).get("amountInTripCurrency").isNull()).isTrue();
        assertThat(list.get("deadlines").get(4).get("doneBySource").asBoolean()).isFalse();
    }

    /** Ändert sich die Quelle, ändert sich die Frist: neues Datum, bezahlt – und bezahlte Zahlungen führt das Budget. */
    @Test
    void quellAenderungAendertDieFrist() throws Exception {
        String id = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        JsonNode created = createItemJson(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                + payment(today.plusDays(5), "300") + "," + payment(today.plusDays(40), "1200") + "]"));
        String itemId = created.get("id").asText();
        String anzahlung = created.get("payments").get(0).get("id").asText();
        String base = "/api/v1/trips/" + id + "/budget/items/" + itemId;

        // Zahlung in der Quelle verlegt: die Frist wandert mit, das Häkchen (noch keins) mit der Zahlungs-Id
        mvc.perform(put(base).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(
                item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                        + "{\"id\":\"" + anzahlung + "\",\"date\":\"" + today.plusDays(6) + "\",\"amount\":300},"
                        + "{\"id\":\"" + created.get("payments").get(1).get("id").asText() + "\",\"date\":\"" + today.plusDays(40)
                        + "\",\"amount\":1200}]"))).andExpect(status().isOk());
        JsonNode moved = deadline(owner, id, anzahlung);
        assertThat(moved.get("dueOn").asText()).isEqualTo(today.plusDays(6).toString());
        assertThat(moved.get("status").asText()).isEqualTo("OPEN");

        // Häkchen in der Liste …
        JsonNode done = json(mvc.perform(put("/api/v1/trips/" + id + "/deadlines/BUDGET_PAYMENT/" + anzahlung)
                        .with(as(owner)).contentType(MediaType.APPLICATION_JSON).content("{\"done\":true}"))
                .andExpect(status().isOk()));
        assertThat(deadline(done, anzahlung).get("status").asText()).isEqualTo("DONE");
        assertThat(deadline(done, anzahlung).get("doneOn").asText()).isEqualTo(today.toString());
        assertThat(deadline(done, anzahlung).get("doneBySource").asBoolean()).isFalse();

        // … bezahlt man die Zahlung im Budget, führt das Budget den Termin – und das Häkchen zeigt nur noch an
        mvc.perform(put(base).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(
                item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                        + "{\"id\":\"" + anzahlung + "\",\"date\":\"" + today.plusDays(6) + "\",\"amount\":300,"
                        + "\"paidOn\":\"" + today.minusDays(1) + "\",\"paidBy\":\"" + owner + "\"},"
                        + "{\"id\":\"" + created.get("payments").get(1).get("id").asText() + "\",\"date\":\"" + today.plusDays(40)
                        + "\",\"amount\":1200}]"))).andExpect(status().isOk());
        JsonNode paid = deadline(owner, id, anzahlung);
        assertThat(paid.get("status").asText()).isEqualTo("DONE");
        assertThat(paid.get("doneOn").asText()).isEqualTo(today.minusDays(1).toString());
        assertThat(paid.get("doneBySource").asBoolean()).isTrue();
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/BUDGET_PAYMENT/" + anzahlung).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"done\":false}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Fachmodul")));

        // und wieder auf offen: Listenhäkchen nehmen
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/BUDGET_PAYMENT/" + created.get("payments").get(1).get("id").asText())
                        .with(as(owner)).contentType(MediaType.APPLICATION_JSON).content("{\"done\":true}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/BUDGET_PAYMENT/" + created.get("payments").get(1).get("id").asText())
                        .with(as(owner)).contentType(MediaType.APPLICATION_JSON).content("{\"done\":false}"))
                .andExpect(status().isOk());
        assertThat(deadline(owner, id, created.get("payments").get(1).get("id").asText()).get("status").asText())
                .isEqualTo("OPEN");
    }

    /** Abstände je Reise einstellen, ungültige Eingaben, und die Rechte: lesen = Teilnehmer, ändern = OWNER/EDITOR. */
    @Test
    void einstellungenHakenUndRechte() throws Exception {
        String id = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        JsonNode created = createItemJson(owner, id, item("OTHER", "Mietwagen", "\"estimate\":600",
                "\"payments\":[" + payment(today.plusDays(4), "600") + "]"));
        String zahlung = created.get("payments").get(0).get("id").asText();
        UUID viewer = UUID.randomUUID();
        UUID fremder = UUID.randomUUID();
        invite(owner, id, viewer, "VIEWER");
        String deadlinesPath = "/api/v1/trips/" + id + "/deadlines";

        // Standard, dann eingestellt
        // Hamcrest-Matcher statt value(List.of(…)): Spring 7 würde sonst die Immutable-Liste als Zieltyp probieren
        mvc.perform(put(deadlinesPath + "/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"daysBefore\":[14,3,7]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.reminderDays").value(contains(14, 7, 3)));
        assertThat(json(mvc.perform(get(deadlinesPath).with(as(viewer))).andExpect(status().isOk())).get("reminderDays"))
                .hasSize(3);

        mvc.perform(put(deadlinesPath + "/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"daysBefore\":[7,7]}")).andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("doppelt")));
        mvc.perform(put(deadlinesPath + "/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"daysBefore\":[0]}")).andExpect(status().isBadRequest());
        mvc.perform(put(deadlinesPath + "/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"daysBefore\":[]}")).andExpect(status().isBadRequest());

        // VIEWER liest, ändert aber nichts; Fremde sehen die Reise nicht
        mvc.perform(put(deadlinesPath + "/settings").with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"daysBefore\":[5]}")).andExpect(status().isForbidden());
        mvc.perform(put(deadlinesPath + "/BUDGET_PAYMENT/" + zahlung).with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"done\":true}")).andExpect(status().isForbidden());
        mvc.perform(get(deadlinesPath).with(as(fremder))).andExpect(status().isNotFound());
        mvc.perform(put(deadlinesPath + "/BUDGET_PAYMENT/" + UUID.randomUUID()).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"done\":true}")).andExpect(status().isNotFound());
        mvc.perform(put(deadlinesPath + "/BUDGET_PAYMENT/" + zahlung).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"done\":null}")).andExpect(status().isBadRequest());
    }

    /** Die fällige Erinnerung wird im Benachrichtigungsmodul ausgelöst – genau einmal, auch beim zweiten Lauf. */
    @Test
    void faelligeErinnerungLandetImBenachrichtigungskanal() throws Exception {
        String id = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                + payment(today.plusDays(7), "1200") + "," + payment(today.plusDays(2), "100") + ","
                + payment(today.plusDays(5), "50") + "]"), 0);
        createItem(owner, id, item("OTHER", "Mietwagen", "\"estimate\":60",
                "\"payments\":[" + payment(today.plusDays(3), "60") + "]"), 1); // nicht am Standard-Abstand
        UUID tripId = UUID.fromString(id);

        assertThat(reminders.sendDue(today)).isEqualTo(2);
        assertThat(reminders.sendDue(today)).isZero(); // Buchhaltung: kein zweites Mal

        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.notifications WHERE trip_id = ?",
                        Long.class, tripId)).isEqualTo(2));
        JsonNode notifications = json(mvc.perform(get("/api/v1/trips/" + id + "/notifications").with(as(owner)))
                .andExpect(status().isOk()));
        assertThat(notifications).hasSize(2);
        assertThat(notifications).allSatisfy(n -> assertThat(n.get("type").asText()).isEqualTo("DEADLINE_REMINDER"));
        JsonNode inZweiTagen = notification(notifications, "In 2 Tagen: Hotel");
        assertThat(inZweiTagen.get("body").asText())
                .isEqualTo("Zahlung „Hotel“ am " + german(today.plusDays(2)) + " – 100,00 EUR");
        assertThat(inZweiTagen.get("dueOn").asText()).isEqualTo(today.plusDays(2).toString());
        assertThat(inZweiTagen.get("currency").asText()).isEqualTo("EUR");
        assertThat(notification(notifications, "In 7 Tagen: Hotel").get("body").asText())
                .isEqualTo("Zahlung „Hotel“ am " + german(today.plusDays(7)) + " – 1.200,00 EUR");

        // einstellbarer Abstand: 3 Tage → die Mietwagen-Zahlung kommt dazu
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"daysBefore\":[3]}")).andExpect(status().isOk());
        assertThat(reminders.sendDue(today)).isEqualTo(1);
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.notifications WHERE trip_id = ?",
                        Long.class, tripId)).isEqualTo(3));
        assertThat(json(mvc.perform(get("/api/v1/trips/" + id + "/notifications").with(as(owner))).andExpect(status().isOk())))
                .extracting(n -> n.get("title").asText())
                .containsExactlyInAnyOrder("In 2 Tagen: Hotel", "In 7 Tagen: Hotel", "In 3 Tagen: Mietwagen");
    }

    /** Nach TripDeleted sind Häkchen, Abstände und Erinnerungs-Buchhaltung der Reise weg. */
    @Test
    void deletingATripRemovesItsDeadlineState() throws Exception {
        String id = createTrip(owner, "Weg damit", today.plusDays(30), today.plusDays(37));
        JsonNode created = createItemJson(owner, id, item("OTHER", "Hotel", "\"estimate\":300",
                "\"payments\":[" + payment(today.plusDays(7), "300") + "]"));
        UUID tripId = UUID.fromString(id);
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"daysBefore\":[7]}")).andExpect(status().isOk());
        assertThat(reminders.sendDue(today)).isEqualTo(1);
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/BUDGET_PAYMENT/" + created.get("payments").get(0).get("id").asText())
                .with(as(owner)).contentType(MediaType.APPLICATION_JSON).content("{\"done\":true}")).andExpect(status().isOk());
        assertThat(count("deadlines.deadline_done", tripId)).isEqualTo(1);
        assertThat(count("deadlines.reminder_offsets", tripId)).isEqualTo(1);
        assertThat(count("deadlines.reminder_sent", tripId)).isEqualTo(1);

        mvc.perform(delete("/api/v1/trips/" + id).with(as(owner))).andExpect(status().isNoContent());
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(count("deadlines.deadline_done", tripId)).isZero();
            assertThat(count("deadlines.reminder_offsets", tripId)).isZero();
            assertThat(count("deadlines.reminder_sent", tripId)).isZero();
        });
        mvc.perform(get("/api/v1/trips/" + id + "/deadlines").with(as(owner))).andExpect(status().isNotFound());
    }

    /**
     * Die Übersicht über alle Reisen zeigt nur die eigenen, nach Reise gebündelt – die Reise mit der frühesten
     * offenen Frist zuerst, und je Reise, ob der Nutzer dort Häkchen setzen darf.
     */
    @Test
    void uebersichtUeberAlleReisenDesNutzers() throws Exception {
        String sizilien = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        String rom = createTrip(owner, "Rom", today.plusDays(10), today.plusDays(12));
        createItem(owner, sizilien, item("OTHER", "Hotel Sizilien", "\"estimate\":100", "\"payments\":["
                + payment(today.plusDays(5), "100") + "]"), 0);
        createItem(owner, rom, item("OTHER", "Hotel Rom", "\"estimate\":100", "\"payments\":["
                + payment(today.plusDays(1), "100") + "]"), 0);
        UUID fremder = UUID.randomUUID();
        String fremd = createTrip(fremder, "Geheim", today.plusDays(3), today.plusDays(4));
        createItem(fremder, fremd, item("OTHER", "Hotel Geheim", "\"estimate\":100", "\"payments\":["
                + payment(today, "100") + "]"), 0);

        JsonNode all = json(mvc.perform(get("/api/v1/deadlines").with(as(owner))).andExpect(status().isOk()));

        assertThat(all.get("today").asText()).isEqualTo(today.toString());
        JsonNode trips = all.get("trips");
        assertThat(trips).hasSize(2); // „Geheim" gehört einem anderen Nutzer und fehlt
        assertThat(trips.get(0).get("tripId").asText()).isEqualTo(rom); // früheste offene Frist zuerst
        assertThat(trips.get(0).get("editable").asBoolean()).isTrue();
        assertThat(trips.get(0).get("deadlines")).hasSize(1);
        assertThat(trips.get(0).get("deadlines").get(0).get("title").asText()).isEqualTo("Hotel Rom");
        assertThat(trips.get(1).get("tripId").asText()).isEqualTo(sizilien);
        assertThat(trips.get(1).get("deadlines").get(0).get("title").asText()).isEqualTo("Hotel Sizilien");
    }

    // --- Helfer ---

    private long count(String table, UUID tripId) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE trip_id = ?", Long.class, tripId);
    }

    /** Text eines Felders; ein JSON-null wird zu null (Jackson liefert sonst den Text „null“). */
    private static String text(JsonNode node, String field) {
        return node.get(field).isNull() ? null : node.get(field).asText();
    }

    private static JsonNode notification(JsonNode notifications, String title) {
        for (JsonNode n : notifications) {
            if (title.equals(n.get("title").asText())) {
                return n;
            }
        }
        throw new AssertionError("Keine Benachrichtigung „" + title + "“ in " + notifications);
    }

    private static String german(LocalDate date) {
        return date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    }

    private JsonNode deadline(JsonNode list, String referenceId) {
        for (JsonNode d : list.get("deadlines")) {
            if (referenceId.equals(d.get("referenceId").asText())) {
                return d;
            }
        }
        throw new AssertionError("Frist " + referenceId + " fehlt in " + list);
    }

    private JsonNode deadline(UUID user, String tripId, String referenceId) throws Exception {
        return deadline(json(mvc.perform(get("/api/v1/trips/" + tripId + "/deadlines").with(as(user))).andExpect(status().isOk())),
                referenceId);
    }

    /** Keycloak 'sub' ist eine UUID; daher bekommt jeder Test-Nutzer eine UUID als Subject. */
    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private String createTrip(UUID owner, String title, LocalDate start, LocalDate end) throws Exception {
        String body = "{\"title\":\"%s\",\"destination\":\"Rom\",\"startDate\":\"%s\",\"endDate\":\"%s\",\"currency\":\"EUR\"}"
                .formatted(title, start, end);
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private void invite(UUID owner, String tripId, UUID user, String role) throws Exception {
        mvc.perform(post("/api/v1/trips/" + tripId + "/participants").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"%s\"}".formatted(user, role)))
                .andExpect(status().isCreated());
    }

    private void createItem(UUID owner, String tripId, String body, int position) throws Exception {
        createItemJson(owner, tripId, body);
    }

    /** Legt eine Position an und liefert die Antwort – mit den Ids der Zahlungen. */
    private JsonNode createItemJson(UUID owner, String tripId, String body) throws Exception {
        var result = mvc.perform(post("/api/v1/trips/" + tripId + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Eine Zahlung als JSON-Objekt. */
    private static String payment(LocalDate date, String amount) {
        return "{\"date\":\"%s\",\"amount\":%s}".formatted(date, amount);
    }

    /** Eine Position als JSON; {@code fields} sind fertige Schlüssel-Wert-Paare. */
    private static String item(String category, String title, String... fields) {
        return "{\"category\":\"%s\",\"title\":\"%s\"%s}".formatted(category, title,
                fields.length == 0 ? "" : "," + String.join(",", fields));
    }

    /** Gebuchte Unterkunft im Reisezeitraum mit Stornofrist, An- und Restzahlung. */
    private String bookAccommodation(UUID owner, String tripId, LocalDate base) throws Exception {
        var result = mvc.perform(post("/api/v1/trips/" + tripId + "/accommodation-options").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Hotel Colombo","placeName":"Catania","amount":1200,"priceUnit":"TOTAL",
                                 "currency":"EUR","freeCancellationUntil":"%s",
                                 "stay":{"checkInDate":"%s","checkOutDate":"%s"}}
                                """.formatted(base.plusDays(10), base.plusDays(30), base.plusDays(34))))
                .andExpect(status().isCreated())
                .andReturn();
        String optionId = JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asText();
        mvc.perform(post("/api/v1/trips/" + tripId + "/accommodation-options/" + optionId + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isOk());
        return optionId;
    }

    /** Ein Flug am Abend vor der Reise; Rückgabe ist die Id der Strecke. */
    private String createFlight(UUID owner, String tripId, LocalDate day) throws Exception {
        var result = mvc.perform(post("/api/v1/trips/" + tripId + "/routes").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"mode":"FLIGHT","from":{"code":"HAM"},"to":{"code":"FCO"},
                                 "departureAt":"%sT06:10+02:00","arrivalAt":"%sT08:40+02:00","number":"FR 1234"}
                                """.formatted(day, day)))
                .andExpect(status().isCreated())
                .andReturn();
        return JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("id").asText();
    }

    private JsonNode json(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
