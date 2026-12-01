package com.dmnkels.vacationplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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
 * Kosten verteilen (#27): wer trägt was, wer hat schon gezahlt, was bleibt offen – über Kostenpositionen (#26) und
 * Ausgaben hinweg, mit einer gemeinsamen Ausgleichsliste, die auf den Cent stimmt. Anteile stehen an der Position
 * und wirken sofort auf alle Summen; die Summe aller Differenzen ist immer null. Fehler kommen als ProblemDetail
 * (ADR-0011), die Verteilung hat keinen eigenen Datenbestand (ADR-0020).
 */
@Testcontainers
@SpringBootTest
class CostSplitFlowIT {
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
    WebApplicationContext ctx;

    @Autowired
    Clock clock;

    /** Reines JSON-Lesen von Antworten; ohne Web-Umgebung stellt der Kontext keinen Mapper bereit. */
    private static final ObjectMapper JSON = new ObjectMapper();

    MockMvc mvc;

    /** „heute“ aus der Uhr der Anwendung – danach richten sich die Sparvorschläge. */
    private LocalDate today;

    private final UUID owner = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();
    private final UUID clara = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt()) korrekt authentifiziert.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
        today = LocalDate.now(clock);
    }

    /** Reise mit drei Personen; der Reisebeginn liegt fünf Monatsanfänge entfernt – damit ist die Rate bestimmt. */
    private String groupTrip() throws Exception {
        LocalDate start = today.withDayOfMonth(1).plusMonths(5);
        String id = createTrip(owner, "Porto", start, start.plusDays(7));
        invite(owner, id, ben, "EDITOR");
        invite(owner, id, clara, "VIEWER");
        return id;
    }

    /** Gleichmäßig: Soll, gezahlt, offen und Differenz je Person; die Differenzen summieren sich zu null. */
    @Test
    void gleichmaessigRechnetJePersonSollGezahltOffenUndDifferenz() throws Exception {
        String id = groupTrip();
        createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":1500", "\"payments\":["
                + payment(today.plusDays(5), "300") + "," + payment(today.plusDays(40), "1200") + "]"));
        // Ben hat 90 für alle drei ausgegeben
        expense(ben, id, "90", owner, ben, clara);

        JsonNode split = costSplit(owner, id);

        assertThat(split.get("currency").asText()).isEqualTo("EUR");
        assertThat(split.get("today").asText()).isEqualTo(today.toString());
        // Teilnehmer in ihrer Reihenfolge: Organisator zuerst, dann Reihenfolge des Beitritts
        assertThat(split.get("persons")).extracting((JsonNode p) -> UUID.fromString(p.get("userId").asText()))
                .containsExactly(owner, ben, clara);
        // Hotel 1500 gleichmäßig = 500 je; Ausgabe 90 = 30 je – Soll 530. Die Ausgabe ist bezahlt, das Hotel nicht.
        assertPerson(split, owner, "530", "0", "500", "-30", "530");
        assertPerson(split, ben, "530", "90", "500", "60", "500");
        assertPerson(split, clara, "530", "0", "500", "-30", "530");
        assertDifferencesSumToZero(split);
        // Ausgleich: Anna und Clara zahlen Ben je 30 (bei gleichen Beträgen zählt die Nutzer-Id für die Reihenfolge)
        assertThat(split.get("transfers")).hasSize(2);
        assertThat(transfers(split)).extracting(t -> t.from, t -> t.to).containsExactlyInAnyOrder(tuple(owner, ben), tuple(clara, ben));
        assertThat(transfers(split)).extracting(t -> t.amount)
                .containsExactlyInAnyOrder(new BigDecimal("30.00"), new BigDecimal("30.00"));
        // Sparvorschlag (ADR-0020): das Sparziel in gleichen Raten bis zum Reisebeginn – fünf Monatsanfänge.
        // Anna und Clara zahlen den Ausgleich später aus der Gruppe, für sie zählt das ganze Soll; Ben nur das Offene.
        assertThat(person(split, owner).get("savingsRate").decimalValue()).isEqualByComparingTo(rate("530"));
        assertThat(person(split, ben).get("savingsRate").decimalValue()).isEqualByComparingTo(rate("500"));
        assertThat(person(split, clara).get("savingsRate").decimalValue()).isEqualByComparingTo(rate("530"));
        assertThat(person(split, owner).get("savingsDeadline").asText()).isEqualTo(today.withDayOfMonth(1).plusMonths(5).toString());
    }

    /** Anteile an einer Position: 2 : 1 : 0 – und die Änderung wirkt sofort auf alle Summen. */
    @Test
    void anteileAnEinerPositionWirkenSofortAufAlleSummen() throws Exception {
        String id = groupTrip();
        JsonNode created = createItemJson(owner, id, item("ACCOMMODATION", "Doppelzimmer", "\"estimate\":300",
                "\"payments\":[" + paidPayment(today.minusDays(1), "300", ben) + "]",
                "\"splitMode\":\"SHARES\"", "\"shares\":[{\"userId\":\"" + owner + "\",\"weight\":2},{\"userId\":\"" + ben
                        + "\",\"weight\":1}]"));
        String itemId = created.get("id").asText();
        // die Anteile stehen an der Position
        assertThat(created.get("splitMode").asText()).isEqualTo("SHARES");
        assertThat(shares(created)).containsEntry(owner, 2).containsEntry(ben, 1).doesNotContainKey(clara);

        JsonNode split = costSplit(ben, id);

        assertPerson(split, owner, "200", "0", "0", "-200", "200");
        assertPerson(split, ben, "100", "300", "0", "200", "0");
        assertPerson(split, clara, "0", "0", "0", "0", "0");
        assertDifferencesSumToZero(split);
        assertThat(transfers(split)).containsExactly(new Transfer(owner, ben, new BigDecimal("200.00")));

        // zurück auf gleichmäßig – die Position wird als Ganzes ersetzt
        JsonNode changed = json(mvc.perform(put("/api/v1/trips/" + id + "/budget/items/" + itemId).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("ACCOMMODATION", "Doppelzimmer", "\"estimate\":300",
                                "\"payments\":[" + paidPayment(today.minusDays(1), "300", ben) + "]")))
                .andExpect(status().isOk()));
        assertThat(changed.get("splitMode").asText()).isEqualTo("EQUAL");
        assertThat(changed.get("shares")).isEmpty();

        JsonNode equal = costSplit(owner, id);
        assertPerson(equal, owner, "100", "0", "0", "-100", "100");
        assertPerson(equal, ben, "100", "300", "0", "200", "0");
        assertPerson(equal, clara, "100", "0", "0", "-100", "100");
        assertDifferencesSumToZero(equal);
        assertThat(transfers(equal)).extracting(t -> t.from, t -> t.amount.setScale(0, RoundingMode.HALF_UP))
                .containsExactlyInAnyOrder(tuple(owner, new BigDecimal("100")), tuple(clara, new BigDecimal("100")));
    }

    /** Die Ausgleichsliste deckt beide Quellen ab: nur Ausgaben – dann identisch zu den bisherigen Ausgleichsvorschlägen. */
    @Test
    void ausgleichDecktBeideQuellenAbUndStimmtMitDenAusgabenUeberein() throws Exception {
        String id = groupTrip();
        // „Bezahlt“ setzt eine Ausgabe voraus: Clara braucht Bearbeitungsrechte, so wie die Schaltfläche nur mit
        // Bearbeitungsrecht erscheint
        changeRole(owner, id, clara, "EDITOR");
        expense(ben, id, "90", owner, ben, clara);
        expense(owner, id, "60", owner, ben, clara);

        JsonNode split = costSplit(owner, id);
        JsonNode settlements = json(mvc.perform(get("/api/v1/trips/" + id + "/expenses/settlements").with(as(owner)))
                .andExpect(status().isOk()));

        // Anna +10, Ben +40, Clara −50: eine Liste, auf den Cent wie die Ausgaben-Ausgleichsliste
        assertThat(transfers(split)).containsExactlyElementsOf(transfers(settlements));
        assertThat(transfers(split)).containsExactly(new Transfer(clara, ben, new BigDecimal("40.00")),
                new Transfer(clara, owner, new BigDecimal("10.00")));
        assertDifferencesSumToZero(split);

        // kommt eine Kostenposition dazu, zählt sie in derselben Liste: Hotel 300, von Anna bezahlt, gleichmäßig
        // → Anna +10 + 200 = 210, Ben +40 − 100 = −60, Clara −50 − 100 = −150
        createItem(owner, id, item("ACCOMMODATION", "Hotel", "\"estimate\":300",
                "\"payments\":[" + paidPayment(today, "300", owner) + "]"));
        JsonNode combined = costSplit(clara, id);
        assertThat(combined.get("persons")).extracting((JsonNode p) -> UUID.fromString(p.get("userId").asText()),
                        (JsonNode p) -> difference(p).stripTrailingZeros())
                .containsExactly(tuple(owner, new BigDecimal("210.00").stripTrailingZeros()),
                        tuple(ben, new BigDecimal("-60.00").stripTrailingZeros()), tuple(clara, new BigDecimal("-150.00").stripTrailingZeros()));
        assertDifferencesSumToZero(combined);
        assertThat(transfers(combined)).containsExactly(new Transfer(clara, owner, new BigDecimal("150.00")),
                new Transfer(ben, owner, new BigDecimal("60.00")));

        // „Bezahlt“ schließt einen Vorschlag: die Gegenbuchung ist eine Ausgabe des Schuldners für den Empfänger.
        // Clara zahlt 150 für Anna → Clara 0, Anna +60, Ben −60; offen bleibt für niemanden etwas
        expense(clara, id, "150", owner);
        JsonNode settled = costSplit(owner, id);
        assertPerson(settled, clara, "150", "150", "0", "0", "0");
        assertPerson(settled, owner, "300", "360", "0", "60", "0");
        assertPerson(settled, ben, "150", "90", "0", "-60", "60");
        assertThat(transfers(settled)).containsExactly(new Transfer(ben, owner, new BigDecimal("60.00")));
        assertDifferencesSumToZero(settled);
    }

    /** Anteile dürfen nur Teilnehmer tragen; lesen darf jeder der Reise, Fremde sehen nichts (404 statt 403). */
    @Test
    void anteileNurFuerTeilnehmerUndLesenDarJederDerReise() throws Exception {
        String id = groupTrip();
        UUID fremd = UUID.randomUUID();

        // ein Fremder trägt nichts – sonst ließe sich ihm Geld zuschreiben
        mvc.perform(post("/api/v1/trips/" + id + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "Anteil für Fremden", "\"estimate\":100",
                                "\"splitMode\":\"SHARES\"", "\"shares\":[{\"userId\":\"" + fremd + "\",\"weight\":1}]")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("Teilnehmer der Reise")));
        // derselbe Teilnehmer zweimal ist unklar → Feldvalidierung
        mvc.perform(post("/api/v1/trips/" + id + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "Anteil doppelt", "\"estimate\":100", "\"splitMode\":\"SHARES\"",
                                "\"shares\":[{\"userId\":\"" + owner + "\",\"weight\":1},{\"userId\":\"" + owner + "\",\"weight\":2}]")))
                .andExpect(status().isUnprocessableEntity());
        // Gewicht außerhalb 1 bis 1000 – Feldvalidierung, daher 400
        mvc.perform(post("/api/v1/trips/" + id + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("OTHER", "Anteil null", "\"estimate\":100", "\"splitMode\":\"SHARES\"",
                                "\"shares\":[{\"userId\":\"" + owner + "\",\"weight\":0}]")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Betrachter lesen; wer nicht dabei ist, bekommt ein 404
        assertThat(costSplit(clara, id).get("persons")).hasSize(3);
        mvc.perform(get("/api/v1/trips/" + id + "/cost-split").with(as(fremd))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/trips/" + id + "/participants/" + clara).with(as(owner)))
                .andExpect(status().is2xxSuccessful());
        // ohne Anteil trägt eine Person nichts von der Position: sie zählt nur für Ben
        createItem(owner, id, item("OTHER", "Nur für Ben", "\"estimate\":100", "\"splitMode\":\"SHARES\"",
                "\"shares\":[{\"userId\":\"" + ben + "\",\"weight\":1}]"));
        JsonNode split = costSplit(owner, id);
        assertThat(split.get("persons")).extracting(p -> UUID.fromString(p.get("userId").asText())).containsExactly(owner, ben);
        assertPerson(split, owner, "0", "0", "0", "0", "0");
        assertPerson(split, ben, "100", "0", "100", "0", "100");
    }

    // --- Hilfsmittel ---

    /** Eine Überweisung der Ausgleichsliste: {@code from} zahlt {@code amount} an {@code to}. */
    private record Transfer(UUID from, UUID to, BigDecimal amount) {
    }

    private static List<Transfer> transfers(JsonNode split) {
        List<Transfer> out = new ArrayList<>();
        for (JsonNode t : split.isArray() ? split : split.get("transfers")) {
            out.add(new Transfer(UUID.fromString(t.get("from").asText()), UUID.fromString(t.get("to").asText()),
                    t.get("amount").decimalValue().setScale(2, RoundingMode.HALF_UP)));
        }
        return out;
    }

    private static JsonNode person(JsonNode split, UUID user) {
        for (JsonNode p : split.get("persons")) {
            if (user.toString().equals(p.get("userId").asText())) {
                return p;
            }
        }
        throw new AssertionError("Person " + user + " fehlt in " + split);
    }

    private static BigDecimal difference(JsonNode person) {
        return person.get("difference").decimalValue();
    }

    private static String amount(BigDecimal value) {
        return value.toPlainString();
    }

    private static java.util.Map<UUID, Integer> shares(JsonNode item) {
        java.util.Map<UUID, Integer> out = new java.util.HashMap<>();
        for (JsonNode s : item.get("shares")) {
            out.put(UUID.fromString(s.get("userId").asText()), s.get("weight").asInt());
        }
        return out;
    }

    /** Soll, gezahlt, offen, Differenz und Sparziel einer Person – alle auf den Cent. */
    private static void assertPerson(JsonNode split, UUID user, String share, String paid, String open, String difference,
                                     String savingsTarget) {
        JsonNode p = person(split, user);
        assertThat(p.get("share").decimalValue()).as("Soll " + user).isEqualByComparingTo(share);
        assertThat(p.get("paid").decimalValue()).as("gezahlt " + user).isEqualByComparingTo(paid);
        assertThat(p.get("open").decimalValue()).as("offen " + user).isEqualByComparingTo(open);
        assertThat(p.get("difference").decimalValue()).as("Differenz " + user).isEqualByComparingTo(difference);
        assertThat(p.get("savingsTarget").decimalValue()).as("Sparziel " + user).isEqualByComparingTo(savingsTarget);
    }

    /** Die Invariante der Verteilung: was einer zu viel gezahlt hat, fehlt den anderen genau. */
    private static void assertDifferencesSumToZero(JsonNode split) {
        BigDecimal sum = BigDecimal.ZERO;
        for (JsonNode p : split.get("persons")) {
            sum = sum.add(p.get("difference").decimalValue());
        }
        assertThat(sum).isEqualByComparingTo(BigDecimal.ZERO);
    }

    /** Monatsrate wie die Anwendung: Ziel / volle Monatsanfänge bis zur Frist (fünf), auf Cent gerundet. */
    private BigDecimal rate(String target) {
        return new BigDecimal(target).divide(BigDecimal.valueOf(5), 2, RoundingMode.HALF_UP);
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

    private void changeRole(UUID owner, String tripId, UUID user, String role) throws Exception {
        mvc.perform(put("/api/v1/trips/" + tripId + "/participants/" + user).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"%s\"}".formatted(role)))
                .andExpect(status().isOk());
    }

    private void invite(UUID owner, String tripId, UUID user, String role) throws Exception {
        mvc.perform(post("/api/v1/trips/" + tripId + "/participants").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"%s\"}".formatted(user, role)))
                .andExpect(status().isCreated());
    }

    private void createItem(UUID owner, String tripId, String body) throws Exception {
        createItemJson(owner, tripId, body);
    }

    /** Legt eine Position an und liefert die Antwort – mit Anteilen und den Ids der Zahlungen. */
    private JsonNode createItemJson(UUID owner, String tripId, String body) throws Exception {
        var result = mvc.perform(post("/api/v1/trips/" + tripId + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Eine Ausgabe: {@code payer} hat {@code amount} für die Teilnehmer bezahlt (ohne Angabe: nur für sich). */
    private void expense(UUID payer, String tripId, String amount, UUID... participants) throws Exception {
        StringBuilder users = new StringBuilder();
        for (UUID user : participants.length == 0 ? new UUID[] {payer} : participants) {
            users.append(users.length() == 0 ? "" : ",").append("\"").append(user).append("\"");
        }
        mvc.perform(post("/api/v1/trips/" + tripId + "/expenses").with(as(payer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payerId\":\"%s\",\"amount\":%s,\"description\":\"Ausgabe\",\"date\":\"%s\",\"participants\":[%s]}"
                                .formatted(payer, amount, today, users)))
                .andExpect(status().isCreated());
    }

    /** Eine offene Zahlung als JSON-Objekt. */
    private static String payment(LocalDate date, String amount) {
        return "{\"date\":\"%s\",\"amount\":%s}".formatted(date, amount);
    }

    /** Eine bereits geleistete Zahlung als JSON-Objekt – mit Tag und Zahler. */
    private static String paidPayment(LocalDate date, String amount, UUID paidBy) {
        return "{\"date\":\"%s\",\"amount\":%s,\"paidOn\":\"%s\",\"paidBy\":\"%s\"}".formatted(date, amount, date, paidBy);
    }

    /** Eine Position als JSON; {@code fields} sind fertige Schlüssel-Wert-Paare. */
    private static String item(String category, String title, String... fields) {
        return "{\"category\":\"%s\",\"title\":\"%s\"%s}".formatted(category, title,
                fields.length == 0 ? "" : "," + String.join(",", fields));
    }

    private JsonNode costSplit(UUID user, String tripId) throws Exception {
        return json(mvc.perform(get("/api/v1/trips/" + tripId + "/cost-split").with(as(user))).andExpect(status().isOk()));
    }

    private JsonNode json(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
