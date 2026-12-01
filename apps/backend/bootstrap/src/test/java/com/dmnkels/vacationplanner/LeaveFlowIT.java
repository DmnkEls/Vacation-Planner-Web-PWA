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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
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
 * Urlaubstage (#33): Kontingent und Arbeitstage je Jahr festlegen, verplante Tage aus Reisen mit festem Zeitraum
 * und eigene Einträge sehen, und die besten Blöcke empfohlen bekommen – mit echten Feiertagen (Jollyday, NRW).
 * Alles ist rein persönlich: Die Nutzer-ID kommt aus dem Token, ein anderer sieht nichts davon.
 */
@Testcontainers
@SpringBootTest
class LeaveFlowIT {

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

    /** Reines JSON-Lesen von Antworten; ohne Web-Umgebung stellt der Kontext keinen Mapper bereit. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Festes Jahr für alle Szenarien; die Feiertage 2027 in NRW stehen in Jollyday. */
    private static final int YEAR = 2027;

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt()) korrekt authentifiziert.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
    }

    /** Keycloak 'sub' ist eine UUID; daher bekommt jeder Test-Nutzer eine UUID als Subject. */
    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private static String leave(String path) {
        return "/api/v1/leave" + path;
    }

    // --- Einstellungen ---

    @Test
    void ohneEinstellungenGiltDasStandardkontingentMitHinweis() throws Exception {
        UUID user = UUID.randomUUID();

        mvc.perform(get(leave("/years/" + YEAR)).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(YEAR))
                .andExpect(jsonPath("$.settingsConfigured").value(false))
                .andExpect(jsonPath("$.settings.allowanceDays").value(30))
                .andExpect(jsonPath("$.settings.workingDays").value(contains(1, 2, 3, 4, 5)))
                .andExpect(jsonPath("$.settings.subdivision").value(nullValue()))
                .andExpect(jsonPath("$.trips").isEmpty())
                .andExpect(jsonPath("$.entries").isEmpty())
                .andExpect(jsonPath("$.summary.allowanceDays").value(30))
                .andExpect(jsonPath("$.summary.plannedTotal").value(0))
                .andExpect(jsonPath("$.summary.remaining").value(30))
                .andExpect(jsonPath("$.holidaysAvailable").value(true))
                .andExpect(jsonPath("$.note").value(containsString("Noch keine Einstellungen")));
    }

    @Test
    void einstellungenWerdenGespeichertUndUngueltigeAbgelehnt() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[1,2,3,4,5],\"subdivision\":\"nw\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(YEAR))
                .andExpect(jsonPath("$.allowanceDays").value(28))
                .andExpect(jsonPath("$.workingDays").value(contains(1, 2, 3, 4, 5)))
                .andExpect(jsonPath("$.subdivision").value("nw"));

        mvc.perform(get(leave("/years/" + YEAR)).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settingsConfigured").value(true))
                .andExpect(jsonPath("$.summary.remaining").value(28))
                .andExpect(jsonPath("$.note").value(nullValue()));

        // Kontingent außerhalb 0–366, keine Arbeitstage, unbekannte Region und ein Jahr außerhalb 2000–2100.
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":400,\"workingDays\":[1,2,3,4,5]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("0 und 366")));
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("workingDays fehlt")));
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[1,2,3,4,5],\"subdivision\":\"xx\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Unbekannte Feiertagsregion")));
        mvc.perform(put(leave("/years/1999/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[1,2,3,4,5]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("2000 und 2100")));

        // Ein viertägiger Arbeitstag ändert sofort, was eine Woche kostet: 4 statt 5 Urlaubstage.
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[1,2,3,4]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingDays").value(contains(1, 2, 3, 4)));
    }

    // --- Verplante Tage ---

    @Test
    void reisenMitFestemZeitraumZaehlenAutomatischUndIdeenNicht() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":28,\"workingDays\":[1,2,3,4,5],\"subdivision\":\"nw\"}"))
                .andExpect(status().isOk());

        // Mi 24.3. bis Mo 29.3.2027, reserviert: Karfreitag und Ostermontag sind frei, der Samstag und Sonntag sowieso –
        // nur der Mittwoch und Donnerstag kosten Urlaubstage.
        String ostern = createTrip(user, "Ostern an der See", "2027-03-24", "2027-03-29");
        // Eine Idee ohne Zeitraum plant noch nichts; ein Teilnehmer ohne eigenen Urlaub sieht sie bei sich nicht.
        createIdea(user, "Portugal, irgendwann");

        mvc.perform(get(leave("/years/" + YEAR)).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips").isArray())
                .andExpect(jsonPath("$.trips[*].tripId").value(hasItem(ostern)))
                .andExpect(jsonPath("$.trips[0].title").value("Ostern an der See"))
                .andExpect(jsonPath("$.trips[0].startDate").value("2027-03-24"))
                .andExpect(jsonPath("$.trips[0].endDate").value("2027-03-29"))
                .andExpect(jsonPath("$.trips[0].leaveDays").value(2))
                .andExpect(jsonPath("$.summary.fromTrips").value(2))
                .andExpect(jsonPath("$.summary.ownEntries").value(0))
                .andExpect(jsonPath("$.summary.plannedTotal").value(2))
                .andExpect(jsonPath("$.summary.remaining").value(26));

        // Ein anderer Nutzer hat die Reise nicht auf dem Schirm: sein Kontingent bleibt unangetastet.
        mvc.perform(get(leave("/years/" + YEAR)).with(as(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips").isEmpty())
                .andExpect(jsonPath("$.summary.fromTrips").value(0));
    }

    @Test
    void eigeneEintraegeZaehlenSindPersoenlichUndEinTagNurEinmal() throws Exception {
        UUID user = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        String leaveId = addEntry(user, "2027-05-07", "LEAVE", "Brückentag nach Himmelfahrt");
        addEntry(user, "2027-05-04", "BLOCKED", "Projektabschluss");

        // Nach Datum sortiert: der Sperrtag Anfang Mai steht vor dem Urlaubstag.
        mvc.perform(get(leave("/years/" + YEAR + "/entries")).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].date").value("2027-05-04"))
                .andExpect(jsonPath("$[0].kind").value("BLOCKED"))
                .andExpect(jsonPath("$[0].note").value("Projektabschluss"))
                .andExpect(jsonPath("$[1].id").value(leaveId))
                .andExpect(jsonPath("$[1].date").value("2027-05-07"))
                .andExpect(jsonPath("$[1].kind").value("LEAVE"))
                .andExpect(jsonPath("$[1].note").value("Brückentag nach Himmelfahrt"));

        // Gesperrt ist kein Urlaubstag: nur der LEAVE-Eintrag zählt ins Kontingent.
        mvc.perform(get(leave("/years/" + YEAR)).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries").isArray())
                .andExpect(jsonPath("$.entries[*].id").value(hasItem(leaveId)))
                .andExpect(jsonPath("$.summary.ownEntries").value(1))
                .andExpect(jsonPath("$.summary.plannedTotal").value(1))
                .andExpect(jsonPath("$.summary.remaining").value(29));

        // Ein anderer sieht den Eintrag nicht und darf ihn nicht löschen; ein zweiter Eintrag am selben Tag ist ein Konflikt.
        mvc.perform(get(leave("/years/" + YEAR + "/entries")).with(as(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(not(hasItem(leaveId))));
        mvc.perform(delete(leave("/entries/" + leaveId)).with(as(other)))
                .andExpect(status().isNotFound());
        mvc.perform(post(leave("/entries")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2027-05-07\",\"kind\":\"BLOCKED\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Ungültige Eingaben: kein Datum, kein bekannten Typ, zu langer Hinweis.
        mvc.perform(post(leave("/entries")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"LEAVE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("date fehlt")));
        mvc.perform(post(leave("/entries")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2027-05-08\",\"kind\":\"URLAUB\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("LEAVE oder BLOCKED")));
        mvc.perform(post(leave("/entries")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2027-05-08\",\"kind\":\"LEAVE\",\"note\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("500 Zeichen")));

        mvc.perform(delete(leave("/entries/" + leaveId)).with(as(user)))
                .andExpect(status().isNoContent());
        mvc.perform(get(leave("/years/" + YEAR)).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.ownEntries").value(0))
                .andExpect(jsonPath("$.entries[*].kind").value(hasItem("BLOCKED")));
        mvc.perform(delete(leave("/entries/" + leaveId)).with(as(user)))
                .andExpect(status().isNotFound());
    }

    // --- Empfehlung ---

    @Test
    void empfehlungNutztDieFeiertageDerRegionUndMeidetVerplanteTage() throws Exception {
        UUID user = UUID.randomUUID();
        // Ohne Region nur bundesweite Feiertage: Heilige Drei Könige fehlt, der Neujahrsblock kostet sechs Urlaubstage,
        // Ostern ist der beste Block.
        mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user))
                        .queryParam("days", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(YEAR))
                .andExpect(jsonPath("$.daysRequested").value(5))
                .andExpect(jsonPath("$.blocksRequested").value(1))
                .andExpect(jsonPath("$.holidaysAvailable").value(true))
                .andExpect(jsonPath("$.note").value(nullValue()))
                .andExpect(jsonPath("$.proposals[0].startDate").value("2027-03-19"))
                .andExpect(jsonPath("$.proposals[0].endDate").value("2027-03-29"))
                .andExpect(jsonPath("$.proposals[0].leaveDays").value(5))
                .andExpect(jsonPath("$.proposals[0].freeDays").value(11))
                .andExpect(jsonPath("$.proposals[0].freeDaysPerLeaveDay").value(2.20))
                .andExpect(jsonPath("$.proposals[0].holidaysUsed").value(2))
                .andExpect(jsonPath("$.proposals[0].holidays[*].name").value(hasItem("Karfreitag")))
                .andExpect(jsonPath("$.proposals[0].bridgeDays[0]").value("2027-03-25"));

        // Mit der Region NRW kommen Fronleichnam und Allerheiligen dazu. Die Reise über Ostern 2027 (24.3.–29.3.) ist
        // reserviert und damit belegt – Ostern 2027 fällt raus. Am meisten frei gibt es für 5 Urlaubstage nun über
        // Ostern 2028: Fr 7.4. genommen, Karfreitag und Ostermontag dazu, Do 13.4. als Brückentag – 11 freie Tage.
        saveSettings(user, 28, "[1,2,3,4,5]", "nw");
        createTrip(user, "Ostern an der See", "2027-03-24", "2027-03-29");

        String body = mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user))
                        .queryParam("days", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposals[0].startDate").value("2028-04-07"))
                .andExpect(jsonPath("$.proposals[0].endDate").value("2028-04-17"))
                .andExpect(jsonPath("$.proposals[0].leaveDays").value(5))
                .andExpect(jsonPath("$.proposals[0].freeDays").value(11))
                .andExpect(jsonPath("$.proposals[0].freeDaysPerLeaveDay").value(2.20))
                .andExpect(jsonPath("$.proposals[0].holidaysUsed").value(2))
                .andExpect(jsonPath("$.proposals[0].holidays[*].name").value(hasItem("Karfreitag")))
                .andExpect(jsonPath("$.proposals[0].holidays[*].name").value(hasItem("Ostermontag")))
                .andExpect(jsonPath("$.proposals[0].bridgeDays").value(contains("2028-04-13")))
                .andExpect(jsonPath("$.proposals[0].leaveDaysByYear.2028").value(5))
                .andReturn().getResponse().getContentAsString();
        JsonNode proposals = JSON.readTree(body).get("proposals");
        // Der Block liegt ganz in 2028 – die Verteilung kennt kein 2027.
        assertThat(proposals.get(0).get("leaveDaysByYear").has("2027")).isFalse();
        for (JsonNode proposal : proposals) {
            boolean before = proposal.get("endDate").asText().compareTo("2027-03-24") < 0;
            boolean after = proposal.get("startDate").asText().compareTo("2027-03-29") > 0;
            assertThat(before || after).as("Block %s liegt über der reservierten Reise", proposal).isTrue();
        }
        // Der Block um den 1. Mai bleibt eine Alternative: Fr 30.4. genommen, Tag der Arbeit und Christi Himmelfahrt
        // frei dazu, Brückentage 5.5. und 7.5. – 10 Tage frei.
        JsonNode ersteMai = proposalStarting(proposals, "2027-04-30");
        assertThat(ersteMai.get("endDate").asText()).isEqualTo("2027-05-09");
        assertThat(ersteMai.get("freeDays").asInt()).isEqualTo(10);
        assertThat(ersteMai.get("bridgeDays").toString()).contains("2027-05-05", "2027-05-07");
        // Allerheiligen (Mo 1.11.) gibt es nur in NRW: Sa 23.10. bis Mo 1.11. kostet 5 Urlaubstage und nutzt den Feiertag.
        // Der gleich gute Block 30.10. bis 8.11. überlappt damit – bei Gleichstand gewinnt der frühere Beginn.
        JsonNode allerheiligen = proposalStarting(proposals, "2027-10-23");
        assertThat(allerheiligen.get("endDate").asText()).isEqualTo("2027-11-01");
        assertThat(allerheiligen.get("leaveDays").asInt()).isEqualTo(5);
        assertThat(allerheiligen.get("freeDays").asInt()).isEqualTo(10);
        assertThat(allerheiligen.get("holidaysUsed").asInt()).isEqualTo(1);
        assertThat(allerheiligen.get("holidays").toString()).contains("2027-11-01").contains("Allerheiligen");
        assertThat(allerheiligen.get("bridgeDays").isEmpty()).isTrue(); // vor dem Feiertag liegt nur Wochenende

        // Ohne days: das Restkontingent (28 − 2 = 26). Mit blocks=2 wird auf zwei Blöcke verteilt, nie über das Budget.
        mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysRequested").value(26))
                .andExpect(jsonPath("$.proposals[0].leaveDays").value(26));
        String plan = mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user))
                        .queryParam("days", "10").queryParam("blocks", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocksRequested").value(2))
                .andExpect(jsonPath("$.proposals.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        int leaveDays = 0;
        for (JsonNode proposal : JSON.readTree(plan).get("proposals")) {
            leaveDays += proposal.get("leaveDays").asInt();
        }
        assertThat(leaveDays).isEqualTo(10);

        mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user)).queryParam("blocks", "0"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Blöcke: 1 bis")));
        mvc.perform(get(leave("/years/" + YEAR + "/recommendations")).with(as(user)).queryParam("days", "-1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("nicht negativ")));
    }

    // --- Urlaubstage je Reise ---

    @Test
    void reiseZeigtUrlaubstageJeMoeglichemZeitraumUndFestemZeitraum() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        saveSettings(owner, 28, "[1,2,3,4,5]", "nw");
        String trip = createIdea(owner, "Portugal, irgendwann");
        String pfingsten = addPeriod(owner, trip, "2027-05-15", "2027-05-23");
        String juni = addPeriod(owner, trip, "2027-06-12", "2027-06-18");
        invite(owner, trip, viewer, "VIEWER");

        // Pfingstmontag 17.5. kostet nichts: 4 statt 5 Urlaubstage – der günstigere Zeitraum ist markiert.
        // Der Betrachter hat keine eigenen Einstellungen: für ihn wird mit dem Standard gerechnet (bundesweite Feiertage).
        String body = mvc.perform(get(leave("/trips/" + trip)).with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripId").value(trip))
                .andExpect(jsonPath("$.title").value("Portugal, irgendwann"))
                .andExpect(jsonPath("$.fixedLeaveDays").value(nullValue()))
                .andExpect(jsonPath("$.workingDays").value(contains(1, 2, 3, 4, 5)))
                .andExpect(jsonPath("$.subdivision").value(nullValue()))
                .andExpect(jsonPath("$.periods.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        JsonNode periods = JSON.readTree(body).get("periods");
        assertThat(costOf(periods, pfingsten)).isEqualTo(4);
        assertThat(cheapestOf(periods, pfingsten)).isTrue();
        assertThat(costOf(periods, juni)).isEqualTo(5);
        assertThat(cheapestOf(periods, juni)).isFalse();

        // Mit reserviertem Zeitraum steht die Zahl der Reise: Mo 14.6. bis Fr 18.6. sind fünf Urlaubstage – für den
        // Organisator gerechnet, der NRW eingestellt hat.
        mvc.perform(put("/api/v1/trips/" + trip).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Portugal, irgendwann\",\"startDate\":\"2027-06-12\",\"endDate\":\"2027-06-18\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/trips/" + trip + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(leave("/trips/" + trip)).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subdivision").value("nw"))
                .andExpect(jsonPath("$.fixedLeaveDays").value(5));

        // Wer die Reise nicht sehen darf, bekommt 404 statt 403 – die Existenz bleibt verborgen.
        mvc.perform(get(leave("/trips/" + trip)).with(as(stranger)))
                .andExpect(status().isNotFound());
    }

    @Test
    void ohneTokenGibtEsKeineUrlaubstage() throws Exception {
        mvc.perform(get(leave("/years/" + YEAR)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(leave("/entries"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2027-05-07\",\"kind\":\"LEAVE\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Helfer ---

    private void saveSettings(UUID user, int allowanceDays, String workingDays, String subdivision) throws Exception {
        mvc.perform(put(leave("/years/" + YEAR + "/settings")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowanceDays\":%d,\"workingDays\":%s,\"subdivision\":\"%s\"}"
                                .formatted(allowanceDays, workingDays, subdivision)))
                .andExpect(status().isOk());
    }

    private String addEntry(UUID user, String date, String kind, String note) throws Exception {
        String content = note == null
                ? "{\"date\":\"%s\",\"kind\":\"%s\"}".formatted(date, kind)
                : "{\"date\":\"%s\",\"kind\":\"%s\",\"note\":\"%s\"}".formatted(date, kind, note);
        String body = mvc.perform(post(leave("/entries")).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asText();
    }

    private String createTrip(UUID owner, String title, String start, String end) throws Exception {
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("{\"title\":\"%s\",\"destination\":\"Rom\",\"startDate\":\"%s\",\"endDate\":\"%s\","
                                + "\"currency\":\"EUR\"}").formatted(title, start, end)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        String id = location.substring(location.lastIndexOf('/') + 1);
        // Erst ab „reserviert" gilt der Zeitraum als fest und zählt als verplant; eine Idee mit Datum zählt nicht.
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isOk());
        return id;
    }

    /** Idee mit nur einem Namen: Ziel und Zeitraum sind optional. */
    private String createIdea(UUID owner, String title) throws Exception {
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"%s\"}".formatted(title)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private String addPeriod(UUID user, String tripId, String start, String end) throws Exception {
        String location = mvc.perform(post("/api/v1/trips/" + tripId + "/periods").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"%s\",\"endDate\":\"%s\",\"preferred\":false}".formatted(start, end)))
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

    private static JsonNode proposalStarting(JsonNode proposals, String startDate) {
        for (JsonNode proposal : proposals) {
            if (proposal.get("startDate").asText().equals(startDate)) return proposal;
        }
        throw new AssertionError("Kein Vorschlag ab " + startDate + " in " + proposals);
    }

    private static int costOf(JsonNode periods, String periodId) {
        for (JsonNode period : periods) {
            if (period.get("periodId").asText().equals(periodId)) {
                return period.get("leaveDays").asInt();
            }
        }
        throw new AssertionError("Zeitraum " + periodId + " fehlt in " + periods);
    }

    private static boolean cheapestOf(JsonNode periods, String periodId) {
        for (JsonNode period : periods) {
            if (period.get("periodId").asText().equals(periodId)) {
                return period.get("cheapest").asBoolean();
            }
        }
        throw new AssertionError("Zeitraum " + periodId + " fehlt in " + periods);
    }
}
