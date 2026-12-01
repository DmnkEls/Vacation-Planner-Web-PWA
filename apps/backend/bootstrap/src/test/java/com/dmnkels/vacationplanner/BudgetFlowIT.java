package com.dmnkels.vacationplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dmnkels.vacationplanner.budget.application.BudgetDeadlines;
import com.dmnkels.vacationplanner.budget.application.BudgetService;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.messaging.OutboxJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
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
 * Kosten je Buchung (#26): Positionen mit Soll- und Ist-Betrag, An- und Restzahlungen, Summen je Kategorie und
 * gesamt, Fremdwährung, Zugriffsschutz, Fristen, Aufräumen beim Löschen der Reise und die Migration der bisherigen
 * Zahlungsbedingung. Die Ziffern sind handlich nachrechenbar: 1500 + 900 + 1000 USD × 0,9 + 400.
 * Fehler kommen als ProblemDetail (ADR-0011).
 */
@Testcontainers
@SpringBootTest
class BudgetFlowIT {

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
    }

    @Autowired
    OutboxJpaRepository outboxRepo;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WebApplicationContext ctx;

    /** Reines JSON-Lesen von Antworten; ohne Web-Umgebung stellt der Kontext keinen Mapper bereit. */
    private static final ObjectMapper JSON = new ObjectMapper();

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt()) korrekt authentifiziert.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
    }

    @Test
    void costItemsCollectEstimatesPaymentsAndTotalsPerCategory() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Sizilien");
        String base = "/api/v1/trips/" + id + "/budget";

        JsonNode empty = json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk()));
        assertThat(empty.get("items").size()).isZero();
        assertThat(money(empty.get("total"), "open")).isEqualByComparingTo("0.00");
        assertThat(empty.get("categories").size()).isZero();

        createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500",
                "\"payments\":[{\"date\":\"2027-02-01\",\"amount\":300,\"paidOn\":\"2027-01-15\",\"paidBy\":\"" + owner + "\"},{\"date\":\"2027-04-01\",\"amount\":1200}]"), 0);
        createItem(owner, id, item("TRANSPORT", "Flug", "\"estimate\":900", "\"actual\":820",
                "\"bookedBy\":\"" + owner + "\"", "\"payments\":[{\"date\":\"2027-01-10\",\"amount\":820,"
                        + "\"paidOn\":\"2027-01-05\",\"paidBy\":\"" + owner + "\"}]"), 1);
        createItem(owner, id, item("TRANSPORT", "Mietwagen", "\"estimate\":1000", "\"currency\":\"USD\"",
                "\"exchangeRate\":0.9"), 2);
        createItem(owner, id, item("ACTIVITY", "Skipass", "\"estimate\":400"), 3);

        JsonNode budget = json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk()));
        assertThat(budget.get("items").size()).isEqualTo(4);

        JsonNode total = budget.get("total");
        assertThat(money(total, "estimated")).isEqualByComparingTo("3700.00");
        assertThat(money(total, "booked")).isEqualByComparingTo("820.00");
        // maßgeblich: der Ist-Betrag, wo schon gebucht, sonst die Schätzung
        assertThat(money(total, "total")).isEqualByComparingTo("3620.00");
        assertThat(money(total, "paid")).isEqualByComparingTo("1120.00");
        assertThat(money(total, "open")).isEqualByComparingTo("2500.00");

        JsonNode categories = budget.get("categories");
        assertThat(categories.size()).isEqualTo(3); // eine Kategorie ohne Position taucht nicht auf
        assertTotals(categories.get(0), "ACCOMMODATION", "1500", "0", "1500", "300", "1200");
        assertTotals(categories.get(1), "TRANSPORT", "1800", "820", "1720", "820", "900");
        assertTotals(categories.get(2), "ACTIVITY", "400", "0", "400", "0", "400");

        JsonNode usd = budget.get("items").get(2);
        assertThat(usd.get("currency").asText()).isEqualTo("USD");
        assertThat(new BigDecimal(usd.get("exchangeRate").asText())).isEqualByComparingTo("0.9");
        assertThat(money(usd, "estimateInTripCurrency")).isEqualByComparingTo("900.00");
        assertThat(money(usd, "openInTripCurrency")).isEqualByComparingTo("900.00");

        JsonNode first = budget.get("items").get(0);
        // Anzahlung (300 €) ist bezahlt → nächster Termin ist die Restzahlung
        assertThat(first.get("nextDueDate").asText()).isEqualTo("2027-04-01");
        assertThat(money(first, "nextDueAmountInTripCurrency")).isEqualByComparingTo("1200.00");

        // Fristenliste (#22): jede Zahlung mit Datum, Betrag in Reiserwährung und Titel der Position, früheste zuerst;
        // bezahlte Zahlungen (Flug, Anzahlung Hotel) kommen mit Bezahltag mit, damit die Liste sie als erledigt zeigt
        List<TripDeadlines.TripDeadline> deadlines = deadlinesOf(UUID.fromString(id));
        assertThat(deadlines).extracting(TripDeadlines.TripDeadline::dueOn, TripDeadlines.TripDeadline::title,
                        TripDeadlines.TripDeadline::doneOn)
                .containsExactly(tuple(LocalDate.of(2027, 1, 10), "Flug", LocalDate.of(2027, 1, 5)),
                        tuple(LocalDate.of(2027, 2, 1), "Hotel", LocalDate.of(2027, 1, 15)),
                        tuple(LocalDate.of(2027, 4, 1), "Hotel", null));
        assertThat(deadlines).hasSize(3);
        assertThat(deadlines.get(0).amountInTripCurrency()).isEqualByComparingTo("820.00");
        assertThat(deadlines.get(2).amountInTripCurrency()).isEqualByComparingTo("1200.00");
        assertThat(deadlines).allMatch(d -> BudgetDeadlines.KIND.equals(d.kind()));
        assertThat(deadlines.get(1).referenceId()).isNotEqualTo(deadlines.get(2).referenceId()); // die Id der Zahlung

        // Später erfasste Position mit zwei offenen Zahlungen: Reihenfolge über alle Positionen nach Datum
        createItem(owner, id, item("ACTIVITY", "Stadtführung", "\"estimate\":100",
                "\"payments\":[{\"date\":\"2027-03-01\",\"amount\":50},{\"date\":\"2027-03-10\",\"amount\":50}]"), 4);
        assertThat(deadlinesOf(UUID.fromString(id)))
                .extracting(TripDeadlines.TripDeadline::dueOn, TripDeadlines.TripDeadline::title)
                .containsExactly(tuple(LocalDate.of(2027, 1, 10), "Flug"), tuple(LocalDate.of(2027, 2, 1), "Hotel"),
                        tuple(LocalDate.of(2027, 3, 1), "Stadtführung"), tuple(LocalDate.of(2027, 3, 10), "Stadtführung"),
                        tuple(LocalDate.of(2027, 4, 1), "Hotel"));
    }

    @Test
    void nachDemLoeschenWirdKeinePositionDoppeltVergeben() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Porto");
        String base = "/api/v1/trips/" + id + "/budget";
        String erster = createItem(owner, id, item("OTHER", "Erster", "\"estimate\":10"), 0);
        createItem(owner, id, item("OTHER", "Zweiter", "\"estimate\":10"), 1);
        createItem(owner, id, item("OTHER", "Dritter", "\"estimate\":10"), 2);

        mvc.perform(delete(base + "/items/" + erster).with(as(owner))).andExpect(status().isNoContent());
        // Die Anzahl wäre 3, die höchste vergebene Position ist 2 – die nächste ist 3
        createItem(owner, id, item("OTHER", "Vierter", "\"estimate\":10"), 3);

        JsonNode items = json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk())).get("items");
        assertThat(items).extracting(n -> n.get("position").asInt()).containsExactly(1, 2, 3);
    }

    @Test
    void fremdwaehrungSummiertGezahlteZahlungenVorDerUmrechnung() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Oslo");
        // 10,06 USD × 0,9 = 9,054 → einzeln gerundet 9,05 + 9,05 = 18,10; die Summe 20,12 USD × 0,9 = 18,108 → 18,11
        String body = item("OTHER", "Mietwagen", "\"estimate\":20.12", "\"currency\":\"USD\"", "\"exchangeRate\":0.9",
                "\"payments\":[{\"date\":\"2027-02-01\",\"amount\":10.06,\"paidOn\":\"2027-01-15\",\"paidBy\":\"" + owner
                        + "\"},{\"date\":\"2027-02-08\",\"amount\":10.06,\"paidOn\":\"2027-01-15\",\"paidBy\":\"" + owner + "\"}]");

        JsonNode created = json(mvc.perform(post("/api/v1/trips/" + id + "/budget/items").with(as(owner))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()));

        assertThat(money(created, "paidInTripCurrency")).isEqualByComparingTo("18.11");
        assertThat(money(created, "openInTripCurrency")).isEqualByComparingTo("0.00");
        assertThat(money(created, "totalInTripCurrency")).isEqualByComparingTo("18.11");
    }

    @Test
    void aCostItemIsReplacedAsAWhole() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Lissabon");
        String base = "/api/v1/trips/" + id + "/budget";
        String itemId = createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500",
                "\"payments\":[{\"date\":\"2027-02-01\",\"amount\":300},{\"date\":\"2027-04-01\",\"amount\":1200}]"), 0);
        String anzahlung = json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk()))
                .get("items").get(0).get("payments").get(0).get("id").asText();

        // Anzahlung als bezahlt markiert, Restzahlung neu terminiert, Preis angepasst
        JsonNode replaced = json(mvc.perform(put(base + "/items/" + itemId).with(as(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(item("ACCOMMODATION", "Hotel", "\"estimate\":1600", "\"payments\":[{\"id\":\"" + anzahlung
                        + "\",\"date\":\"2027-02-01\",\"amount\":350,\"paidOn\":\"2027-01-20\",\"paidBy\":\"" + owner
                        + "\"},{\"date\":\"2027-04-15\",\"amount\":1250}]")))
                .andExpect(status().isOk()));
        assertThat(replaced.get("id").asText()).isEqualTo(itemId);
        assertThat(replaced.get("position").asInt()).isZero();
        assertThat(replaced.get("payments").size()).isEqualTo(2);
        assertThat(replaced.get("payments").get(0).get("id").asText()).isEqualTo(anzahlung);
        assertThat(replaced.get("payments").get(0).get("paidOn").asText()).isEqualTo("2027-01-20");
        assertThat(money(replaced, "paidInTripCurrency")).isEqualByComparingTo("350.00");
        assertThat(money(replaced, "openInTripCurrency")).isEqualByComparingTo("1250.00");
        assertThat(replaced.get("nextDueDate").asText()).isEqualTo("2027-04-15");
        assertThat(money(replaced, "nextDueAmountInTripCurrency")).isEqualByComparingTo("1250.00");

        // Die Zahlungen werden immer als Ganzes ersetzt: eine leere Liste entfernt alle
        JsonNode cleared = json(mvc.perform(put(base + "/items/" + itemId).with(as(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(item("ACCOMMODATION", "Hotel", "\"estimate\":1600")))
                .andExpect(status().isOk()));
        assertThat(cleared.get("payments").size()).isZero();
        assertThat(money(cleared, "paidInTripCurrency")).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM budget.payments WHERE cost_item_id = ?",
                Long.class, UUID.fromString(itemId))).isZero();
    }

    @Test
    void invalidCostItemsAreAnsweredAsProblemDetail() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Brügge");
        String base = "/api/v1/trips/" + id + "/budget";
        String itemId = createItem(owner, id, item("OTHER", "Stadtführung", "\"estimate\":50"), 0);

        // Bean Validation → 400 (feldgenau)
        mvc.perform(post(base + "/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"OTHER\",\"title\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Domänenregeln → 422
        assertProblem(post(base + "/items"), owner,
                item("OTHER", "Dollar ohne Kurs", "\"estimate\":100", "\"currency\":\"USD\""), "Kurs");
        assertProblem(post(base + "/items"), owner,
                item("OTHER", "Bezug ohne Id", "\"estimate\":100", "\"referenceType\":\"ACCOMMODATION\""), "Id");
        assertProblem(post(base + "/items"), owner,
                item("OTHER", "Ohne Betrag"), "Betrag");
        assertProblem(post(base + "/items"), owner,
                item("OTHER", "Gebucht von Fremdem", "\"actual\":100", "\"bookedBy\":\"" + UUID.randomUUID() + "\""),
                "Teilnehmer");
        assertProblem(put(base + "/items/" + itemId), owner,
                item("OTHER", "Stadtführung", "\"estimate\":50", "\"payments\":[{\"id\":\"" + UUID.randomUUID()
                        + "\",\"date\":\"2027-05-01\",\"amount\":10}]"),
                "nicht zu dieser Position");

        // mehr Zahlungen als erlaubt weist die Feldvalidierung ab → 400
        mvc.perform(post(base + "/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "Zu viele Zahlungen", "\"estimate\":10", "\"payments\":["
                                + "{\"date\":\"2027-05-01\",\"amount\":1},".repeat(CostItem.MAX_PAYMENTS)
                                + "{\"date\":\"2027-05-01\",\"amount\":1}]")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void moreThanTwoHundredCostItemsAreAConflict() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Langliste");
        String base = "/api/v1/trips/" + id + "/budget";
        String body = item("OTHER", "Kleine Position", "\"estimate\":1");

        for (int i = 0; i < BudgetService.MAX_COST_ITEMS_PER_TRIP; i++) {
            mvc.perform(post(base + "/items").with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated());
        }

        mvc.perform(post(base + "/items").with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        assertThat(json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk())).get("items").size())
                .isEqualTo(BudgetService.MAX_COST_ITEMS_PER_TRIP);
    }

    @Test
    void costItemsAreProtectedLikeTheTrip() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createTrip(owner, "Geheim");
        String other = createTrip(owner, "Andere Reise");
        String base = "/api/v1/trips/" + id + "/budget";
        String itemId = createItem(owner, id, item("OTHER", "Ticket", "\"estimate\":20"), 0);
        invite(owner, id, viewer, "VIEWER");

        // Betrachter liest, ändert aber nichts
        mvc.perform(get(base).with(as(viewer))).andExpect(status().isOk());
        mvc.perform(post(base + "/items").with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "x", "\"estimate\":1")))
                .andExpect(status().isForbidden());
        mvc.perform(delete(base + "/items/" + itemId).with(as(viewer))).andExpect(status().isForbidden());

        // Nicht an der Reise: nicht gefunden
        mvc.perform(get(base).with(as(UUID.randomUUID()))).andExpect(status().isNotFound());

        // Die Id über eine andere Reise ansprechen gilt als nicht gefunden
        String otherBase = "/api/v1/trips/" + other + "/budget";
        mvc.perform(put(otherBase + "/items/" + itemId).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "Ticket", "\"estimate\":20")))
                .andExpect(status().isNotFound());
        mvc.perform(delete(otherBase + "/items/" + itemId).with(as(owner))).andExpect(status().isNotFound());

        mvc.perform(delete(base + "/items/" + itemId).with(as(owner))).andExpect(status().isNoContent());
        assertThat(json(mvc.perform(get(base).with(as(owner))).andExpect(status().isOk())).get("items").size()).isZero();
    }

    /** Löschen einer Reise erzeugt TripDeleted; der Handler des Moduls räumt die Positionen mit auf. */
    @Test
    void deletingATripRemovesItsCostItemsThroughTheEvent() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Weg damit");
        createItem(owner, id, item("OTHER", "Hotel", "\"estimate\":1500",
                "\"payments\":[{\"date\":\"2027-02-01\",\"amount\":300}]"), 0);
        UUID tripId = UUID.fromString(id);
        String payments = "SELECT count(*) FROM budget.payments p JOIN budget.cost_items ci ON ci.id = p.cost_item_id"
                + " WHERE ci.trip_id = ?";
        assertThat(jdbc.queryForObject(payments, Long.class, tripId)).isEqualTo(1);

        mvc.perform(delete("/api/v1/trips/" + id).with(as(owner))).andExpect(status().isNoContent());

        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(outboxRepo.findAll().stream()
                        .anyMatch(e -> e.isPublished() && "TripDeleted".equals(e.getType())
                                && tripId.equals(e.getAggregateId())))
                        .isTrue());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM budget.cost_items WHERE trip_id = ?",
                Long.class, tripId)).isZero();
        assertThat(jdbc.queryForObject(payments, Long.class, tripId)).isZero();
    }

    /**
     * Die bisherige Zahlungsbedingung an der Reise wandert in eine Kostenposition mit geplanten Zahlungen: An- plus
     * Restzahlung als Betrag, fehlt die Restzahlung, wird die Anzahlung über ihren Prozentsatz hochgerechnet.
     * Das Skript selbst wird hier gegen vorbereitete Zeilen ausgeführt – wiederholt, denn es darf nur einmal
     * anschlagen.
     */
    @Test
    void paymentTermsOfATripAreMigratedIntoCostItems() throws Exception {
        // #71: Die fünf Spalten sind mit V1004 aus trips.trips entfernt. Für den Migrationstest wird der alte
        // Stand der Tabelle kurz wiederhergestellt (wie V101 ihn anlegte) und am Ende wieder beseitigt.
        addLegacyPaymentTermsColumns();
        try {
            UUID owner = UUID.randomUUID();
            String withBalance = createTrip(owner, "An und Rest");
            String percentOnly = createTrip(owner, "Nur Prozent");
            String withoutTerms = createTrip(owner, "Ohne Zahlungsbedingung");
            UUID withBalanceId = UUID.fromString(withBalance);
            UUID percentOnlyId = UUID.fromString(percentOnly);
            jdbc.update("UPDATE trips.trips SET deposit_amount = 300, deposit_percent = 20,"
                    + " deposit_due_date = DATE '2027-02-01', balance_amount = 1200, balance_due_date = DATE '2027-04-01'"
                    + " WHERE id = ?", withBalanceId);
            jdbc.update("UPDATE trips.trips SET deposit_amount = 250, deposit_percent = 25,"
                    + " deposit_due_date = DATE '2027-03-01' WHERE id = ?", percentOnlyId);

            String migration = new ClassPathResource("db/migration/budget/V1002__migrate_payment_terms.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            jdbc.execute(migration);
            jdbc.execute(migration);

            JsonNode budget = json(mvc.perform(get("/api/v1/trips/" + withBalance + "/budget").with(as(owner))).andExpect(status().isOk()));
            assertThat(budget.get("items").size()).isEqualTo(1);
            JsonNode migrated = budget.get("items").get(0);
            assertThat(migrated.get("category").asText()).isEqualTo("OTHER");
            assertThat(migrated.get("title").asText()).contains("Zahlungsbedingung");
            assertThat(migrated.get("currency").asText()).isEqualTo("EUR");
            assertThat(money(migrated, "estimate")).isEqualByComparingTo("1500.00");
            assertThat(migrated.get("payments").size()).isEqualTo(2);
            assertThat(migrated.get("payments").get(0).get("date").asText()).isEqualTo("2027-02-01");
            assertThat(money(migrated.get("payments").get(0), "amount")).isEqualByComparingTo("300.00");
            assertThat(migrated.get("payments").get(1).get("date").asText()).isEqualTo("2027-04-01");
            assertThat(money(migrated.get("payments").get(1), "amount")).isEqualByComparingTo("1200.00");
            assertThat(money(budget.get("total"), "open")).isEqualByComparingTo("1500.00");

            JsonNode percent = json(mvc.perform(get("/api/v1/trips/" + percentOnly + "/budget").with(as(owner))).andExpect(status().isOk()));
            assertThat(percent.get("items").size()).isEqualTo(1);
            assertThat(money(percent.get("items").get(0), "estimate")).isEqualByComparingTo("1000.00"); // 250 / 25 %
            assertThat(percent.get("items").get(0).get("payments").size()).isEqualTo(1);

            assertThat(jdbc.queryForObject("SELECT count(*) FROM budget.cost_items WHERE trip_id = ?", Long.class,
                    UUID.fromString(withoutTerms))).isZero();
        } finally {
            dropLegacyPaymentTermsColumns();
        }
    }

    @Test
    void theLegacyPaymentTermsColumnsAreGone() {
        // #71 / V1004: Kein Modul darf die Zahlungsbedingung noch an der Reise lesen oder schreiben.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = 'trips' AND table_name = 'trips'"
                + " AND column_name IN ('deposit_amount', 'deposit_percent', 'deposit_due_date',"
                + " 'balance_amount', 'balance_due_date')", Long.class)).isZero();
    }

    /** Die fünf Spalten aus V101, nur für den Migrationstest; in der migrierten Datenbank gibt es sie nicht mehr. */
    private static final String[] LEGACY_PAYMENT_TERMS_COLUMNS = {
            "deposit_amount NUMERIC(12, 2)", "deposit_percent NUMERIC(5, 2)", "deposit_due_date DATE",
            "balance_amount NUMERIC(12, 2)", "balance_due_date DATE"};

    private void addLegacyPaymentTermsColumns() {
        for (String column : LEGACY_PAYMENT_TERMS_COLUMNS) {
            jdbc.execute("ALTER TABLE trips.trips ADD COLUMN IF NOT EXISTS " + column);
        }
    }

    private void dropLegacyPaymentTermsColumns() {
        for (String column : LEGACY_PAYMENT_TERMS_COLUMNS) {
            jdbc.execute("ALTER TABLE trips.trips DROP COLUMN IF EXISTS " + column.substring(0, column.indexOf(' ')));
        }
    }

    // --- Helfer ---

    /** Keycloak 'sub' ist eine UUID; daher bekommt jeder Test-Nutzer eine UUID als Subject. */
    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private String createTrip(UUID owner, String title) throws Exception {
        String body = "{\"title\":\"%s\",\"destination\":\"Rom\",\"startDate\":\"2026-08-01\","
                + "\"endDate\":\"2026-08-14\",\"currency\":\"EUR\"}".formatted(title);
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

    /** Legt eine Position an und prüft Status und die vergebene Reihenfolge (Reis-Unterressourcen tragen keinen Location-Header). */
    private String createItem(UUID owner, String tripId, String body, int position) throws Exception {
        String base = "/api/v1/trips/" + tripId + "/budget";
        var result = mvc.perform(post(base + "/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created = JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(created.get("position").asInt()).isEqualTo(position);
        return created.get("id").asText();
    }

    /** Die gespeicherte Position aus der Übersicht der Reise. */
    private JsonNode itemById(UUID owner, String tripId, String itemId) throws Exception {
        JsonNode items = json(mvc.perform(get("/api/v1/trips/" + tripId + "/budget").with(as(owner))).andExpect(status().isOk()))
                .get("items");
        for (JsonNode node : items) {
            if (node.get("id").asText().equals(itemId)) {
                return node;
            }
        }
        throw new AssertionError("Position " + itemId + " fehlt in der Übersicht von Trip " + tripId);
    }

    /** Eine Position als JSON; {@code fields} sind fertige Schlüssel-Wert-Paare. */
    private static String item(String category, String title, String... fields) {
        return "{\"category\":\"%s\",\"title\":\"%s\"%s}".formatted(category, title,
                fields.length == 0 ? "" : "," + String.join(",", fields));
    }

    private void assertProblem(MockHttpServletRequestBuilder request, UUID user, String body, String expectedDetail)
            throws Exception {
        mvc.perform(request.with(as(user)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString(expectedDetail)));
    }

    private static void assertTotals(JsonNode node, String category, String estimated, String booked, String total,
                                     String paid, String open) {
        assertThat(node.get("category").asText()).isEqualTo(category);
        assertThat(money(node, "estimated")).isEqualByComparingTo(estimated);
        assertThat(money(node, "booked")).isEqualByComparingTo(booked);
        assertThat(money(node, "total")).isEqualByComparingTo(total);
        assertThat(money(node, "paid")).isEqualByComparingTo(paid);
        assertThat(money(node, "open")).isEqualByComparingTo(open);
    }

    /** Beträge kommen als Dezimalzahlen mit zwei Nachkommastellen; verglichen wird dem Wert nach. */
    private static BigDecimal money(JsonNode node, String field) {
        return new BigDecimal(node.get(field).asText());
    }

    private JsonNode json(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Was alle Module der Fristenliste melden (#22) – das Budget die Zahlungen. */
    private List<TripDeadlines.TripDeadline> deadlinesOf(UUID tripId) {
        return ctx.getBeansOfType(TripDeadlines.class).values().stream()
                .flatMap(port -> port.deadlinesOf(tripId).stream())
                .toList();
    }
}
