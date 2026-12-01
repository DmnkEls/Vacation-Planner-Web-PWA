package com.dmnkels.vacationplanner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dmnkels.vacationplanner.common.domain.TripWriteLock;
import com.dmnkels.vacationplanner.messaging.OutboxJpaRepository;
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

import java.time.Duration;
import java.time.LocalTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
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
 * End-to-End-Fluss gegen eine echte PostgreSQL (Testcontainers) HINTER OAuth2 Resource Server;
 * Domain-Events werden dabei prozessintern über Outbox und Relay zugestellt (ADR-0014). Jeder Nutzer ist ein (gemocktes) JWT mit seiner UUID als Subject.
 * Geprüft werden die Happy Path-Abläufe und – wichtiger – die Grenzen: Fremde sehen nichts,
 * Betrachter dürfen nichts ändern, Fehler kommen als ProblemDetail.
 */
@Testcontainers
@SpringBootTest
class TripsFlowIT {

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
    TripWriteLock tripLock;

    @Autowired
    org.springframework.transaction.support.TransactionTemplate tx;

    /** Reines JSON-Lesen von Antworten; ohne Web-Umgebung stellt der Kontext keinen Mapper bereit. */
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt())
        // korrekt authentifiziert und unautorisierte Calls 401 liefern.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .addFilters(ctx.getBean(com.dmnkels.vacationplanner.web.IdempotencyFilter.class))
                .build();
    }

    /**
     * Schreibende Zugriffe sperren die Reise-Zeile: Der zweite Schreiber wartet, bis die Transaktion des
     * ersten endet (Port {@code TripWriteLock}). Ohne Sperre wäre er nach wenigen Millisekunden durch.
     */
    @Test
    void writesOnTheSameTripWaitForEachOther() throws Exception {
        UUID tripId = UUID.fromString(createTrip(UUID.randomUUID(), "Sperre"));
        CountDownLatch lockedByFirst = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicLong waitedNanos = new AtomicLong();
        Thread first = new Thread(() -> tx.executeWithoutResult(status -> {
            tripLock.acquire(tripId);
            lockedByFirst.countDown();
            awaitQuietly(release);
        }));
        Thread second = new Thread(() -> tx.executeWithoutResult(status -> {
            long start = System.nanoTime();
            tripLock.acquire(tripId);
            waitedNanos.set(System.nanoTime() - start);
        }));

        first.start();
        assertThat(lockedByFirst.await(5, TimeUnit.SECONDS)).as("erster Schreiber hält die Sperre").isTrue();
        second.start();
        second.join(400);
        assertThat(waitedNanos.get()).as("zweiter Schreiber wartet auf den ersten").isZero();

        release.countDown();
        first.join(5_000);
        second.join(5_000);
        assertThat(waitedNanos.get()).isGreaterThan(Duration.ofMillis(300).toNanos());
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Keycloak 'sub' ist eine UUID; daher bekommt jeder Test-Nutzer eine UUID als Subject. */
    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private String createTrip(UUID owner, String title) throws Exception {
        String body = """
                { "title": "%s", "destination": "Rom",
                  "startDate": "2026-08-01", "endDate": "2026-08-14", "currency": "EUR" }
                """.formatted(title);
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

    /** Idee mit nur einem Namen: Ziel und Zeitraum sind optional. */
    private String createIdea(UUID owner, String title) throws Exception {
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"%s\"}".formatted(title)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private void changeStatus(UUID user, String tripId, String status) throws Exception {
        mvc.perform(post("/api/v1/trips/" + tripId + "/status").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + status + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status));
    }

    private org.springframework.test.web.servlet.ResultActions putTrip(UUID user, String tripId, String body)
            throws Exception {
        return mvc.perform(put("/api/v1/trips/" + tripId).with(as(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void statusChangesFollowTheStatusModel() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID editor = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createIdea(owner, "Nur eine Idee");

        // ohne Zeitraum lässt sich nichts reservieren: 422 als ProblemDetail
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Zeitraum")));

        // Zwischenschritte lassen sich nicht überspringen
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("nicht erlaubt")));

        putTrip(owner, id, "{\"title\":\"Nur eine Idee\",\"startDate\":\"2026-09-01\",\"endDate\":\"2026-09-07\"}")
                .andExpect(status().isOk());
        invite(owner, id, editor, "EDITOR");
        invite(owner, id, viewer, "VIEWER");

        // VIEWER darf den Status nicht ändern, EDITOR darf es
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isForbidden());
        changeStatus(editor, id, "RESERVED");

        // kein Wechsel in den gleichen Status
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(editor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isUnprocessableEntity());

        changeStatus(editor, id, "PLANNED");

        // buchen geht erst mit mindestens einer Unterkunft oder Strecke (kommt mit #20/#21)
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(editor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Unterkunft")));

        // aufheben ist jederzeit möglich und verliert nichts
        changeStatus(editor, id, "RESERVED");
        changeStatus(editor, id, "IDEA");
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Nur eine Idee"))
                .andExpect(jsonPath("$.startDate").value("2026-09-01"));
    }

    @Test
    void bookedTripStaysEditableExceptThePeriod() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Gebucht");
        // Bis Unterkünfte und Strecken existieren (#20/#21), ist „gebucht“ über die API noch nicht erreichbar –
        // den Stand deshalb direkt setzen.
        jdbc.update("UPDATE trips.trips SET status = 'BOOKED' WHERE id = ?", UUID.fromString(id));

        putTrip(owner, id, "{\"title\":\"Gebucht & umbenannt\",\"startDate\":\"2026-08-01\",\"endDate\":\"2026-08-14\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Gebucht & umbenannt"))
                .andExpect(jsonPath("$.status").value("BOOKED"));

        putTrip(owner, id, "{\"title\":\"Gebucht & umbenannt\",\"startDate\":\"2026-08-01\",\"endDate\":\"2026-08-21\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("bestätigen")));

        putTrip(owner, id, "{\"title\":\"Gebucht & umbenannt\",\"startDate\":\"2026-08-01\",\"endDate\":\"2026-08-21\","
                        + "\"confirmPeriodChange\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endDate").value("2026-08-21"));

        // archivierte Reisen sind erst nach Reaktivieren wieder bearbeitbar
        changeStatus(owner, id, "ARCHIVED");
        putTrip(owner, id, "{\"title\":\"Später\",\"startDate\":\"2026-08-01\",\"endDate\":\"2026-08-21\"}")
                .andExpect(status().isConflict());
        changeStatus(owner, id, "PLANNED");
        putTrip(owner, id, "{\"title\":\"Wieder offen\",\"startDate\":\"2026-08-01\",\"endDate\":\"2026-08-21\"}")
                .andExpect(status().isOk());
    }

    @Test
    void migrationMapsOldStatusesToTheNewModel() throws Exception {
        // V105 ist Teil der Flyway-Historie und hat die Regel für zulässige Status hinterlegt
        assertThat(jdbc.queryForObject(
                "SELECT success FROM trips.flyway_schema_history WHERE version = '105'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_constraint WHERE conname = 'chk_trips_status'", Integer.class)).isEqualTo(1);

        // Die Zuordnung selbst am Text der Migration prüfen – ausgeführt auf einer Kopie mit Altdaten
        String sql = java.nio.file.Files.readString(java.nio.file.Path.of("..", "modules", "trips", "src", "main",
                "resources", "db", "migration", "trips", "V105__trip_status_model.sql"));
        java.util.List<String> statements = new java.util.ArrayList<>();
        for (String statement : sql.replaceAll("--[^\n]*", "").split(";")) {
            if (!statement.isBlank()) {
                statements.add(statement.strip().replace("trips.trips", "pg_temp.legacy_trips"));
            }
        }
        java.util.List<String> mapped = tx.execute(status -> {
            jdbc.execute("CREATE TEMP TABLE legacy_trips (status VARCHAR(32) NOT NULL)");
            jdbc.execute("INSERT INTO legacy_trips (status) VALUES ('DRAFT'), ('PUBLISHED'), ('DRAFT')");
            statements.forEach(jdbc::execute);
            return jdbc.queryForList("SELECT status FROM pg_temp.legacy_trips ORDER BY status", String.class);
        });
        assertThat(mapped).containsExactly("IDEA", "IDEA", "PLANNED");
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void tripsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/v1/trips"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createReadUpdatePublishDeleteTrip() throws Exception {
        UUID organizer = UUID.randomUUID();
        String createBody = """
                {
                  "title": "Italien 2026",
                  "destination": "Rom",
                  "startDate": "2026-08-01",
                  "endDate": "2026-08-14",
                  "currency": "EUR"
                }
                """;

        String location = mvc.perform(post("/api/v1/trips").with(as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.status").value("IDEA"))
                .andExpect(jsonPath("$.organizerId").value(organizer.toString()))
                .andReturn().getResponse().getHeader("Location");

        String id = location.substring(location.lastIndexOf('/') + 1);

        // der Organisator ist sofort (synchron) OWNER – ohne Umweg über ein Event
        mvc.perform(get("/api/v1/trips/" + id + "/participants").with(as(organizer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(organizer.toString()))
                .andExpect(jsonPath("$[0].role").value("OWNER"));

        mvc.perform(get("/api/v1/trips").with(as(organizer)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].id").value(id));

        mvc.perform(get("/api/v1/trips/" + id).with(as(organizer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Italien 2026"));

        String updateBody = """
                {
                  "title": "Italien & Toskana 2026",
                  "destination": "Rom",
                  "startDate": "2026-08-01",
                  "endDate": "2026-08-21",
                  "paymentTerms": {
                    "depositAmount": 300.00,
                    "depositPercent": 20,
                    "depositDueDate": "2026-03-01",
                    "balanceAmount": 1200.00,
                    "balanceDueDate": "2026-07-01"
                  }
                }
                """;
        mvc.perform(put("/api/v1/trips/" + id).with(as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Italien & Toskana 2026"))
                .andExpect(jsonPath("$.paymentTerms.depositAmount").value(300.00));

        // Statusmodell (#15): erst reservieren, dann festlegen
        changeStatus(organizer, id, "RESERVED");
        changeStatus(organizer, id, "PLANNED");

        mvc.perform(get("/api/v1/trips/" + UUID.randomUUID()).with(as(organizer)))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/trips/" + id).with(as(organizer)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/trips/" + id).with(as(organizer)))
                .andExpect(status().isNotFound());
    }

    @Test
    void strangerSeesAndChangesNothingOfForeignTrips() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        String id = createTrip(owner, "Privat");

        // 404 statt 403: die Existenz fremder Trips bleibt verborgen
        mvc.perform(get("/api/v1/trips/" + id).with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/trips/" + id).with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/trips/" + id + "/participants").with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/trips/" + id + "/expenses").with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/trips/" + id + "/packing").with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/trips/" + id + "/participants").with(as(stranger))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"VIEWER\"}".formatted(stranger)))
                .andExpect(status().isNotFound());

        // und die Liste enthält nur eigene Trips
        mvc.perform(get("/api/v1/trips").with(as(stranger)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }


    @Test
    void invitationLinkJoinsTripAndShowsDisplayNames() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        String id = createTrip(owner, "Einladung");

        mvc.perform(get("/api/v1/me").with(jwt().jwt(j -> j.subject(owner.toString()).claim("name", "Anna Owner"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Anna Owner"));

        String json = mvc.perform(post("/api/v1/trips/" + id + "/invitations").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"EDITOR\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = json.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

        // Nur der Owner darf Links erzeugen; Fremde sehen den Trip nicht
        mvc.perform(post("/api/v1/trips/" + id + "/invitations").with(as(guest))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/v1/invitations/" + token + "/accept")
                        .with(jwt().jwt(j -> j.subject(guest.toString()).claim("name", "Ben Gast"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripId").value(id));

        mvc.perform(get("/api/v1/trips/" + id + "/participants").with(as(owner)))
                .andExpect(jsonPath("$[?(@.userId=='" + guest + "')].displayName").value("Ben Gast"))
                .andExpect(jsonPath("$[?(@.userId=='" + guest + "')].role").value("EDITOR"));

        mvc.perform(post("/api/v1/invitations/unbekannt/accept").with(as(guest)))
                .andExpect(status().isNotFound());
    }


    @Test
    void repeatedRequestWithSameIdempotencyKeyIsAppliedOnce() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Idempotenz");
        String key = UUID.randomUUID().toString();

        mvc.perform(post("/api/v1/trips/" + id + "/packing").with(as(owner)).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Zelt\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/trips/" + id + "/packing").with(as(owner)).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Zelt\"}"))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Idempotent-Replay", "true"));

        mvc.perform(get("/api/v1/trips/" + id + "/packing").with(as(owner)))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void destinationCoordinatesAreStoredAndCanBeCleared() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Wetter");
        String withCoords = """
                { "title": "Wetter", "destination": "Lissabon, Portugal", "latitude": 38.72, "longitude": -9.14 }
                """;
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(withCoords))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").value(38.72))
                .andExpect(jsonPath("$.longitude").value(-9.14));
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(jsonPath("$.latitude").value(38.72));

        String half = "{ \"title\": \"Wetter\", \"latitude\": 38.72 }";
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(half))
                .andExpect(status().is4xxClientError());
        String outOfRange = "{ \"title\": \"Wetter\", \"latitude\": 123, \"longitude\": 0 }";
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(outOfRange))
                .andExpect(status().is4xxClientError());

        String cleared = "{ \"title\": \"Wetter\" }";
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(cleared))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").doesNotExist());
    }

    @Test
    void expenseCanBeDeletedByEditorButNotViewerOrOtherTrip() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createTrip(owner, "Ausgaben");
        String other = createTrip(owner, "Anderer Trip");
        invite(owner, id, viewer, "VIEWER");

        String body = mvc.perform(post("/api/v1/trips/" + id + "/expenses").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 30.00, \"description\": \"Taxi\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String expenseId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mvc.perform(delete("/api/v1/trips/" + id + "/expenses/" + expenseId).with(as(viewer)))
                .andExpect(status().isForbidden());
        // über einen anderen Trip lässt sich die Ausgabe nicht erreichen
        mvc.perform(delete("/api/v1/trips/" + other + "/expenses/" + expenseId).with(as(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/trips/" + id + "/expenses/" + expenseId).with(as(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/trips/" + id + "/expenses").with(as(owner)))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete("/api/v1/trips/" + id + "/expenses/" + expenseId).with(as(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void staleVersionIsRejectedWithConflict() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Version");
        String json = mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andReturn().getResponse().getContentAsString();
        int v = ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.version")).intValue();

        String ok = "{ \"title\": \"Neu\", \"version\": %d }".formatted(v);
        String body = mvc.perform(put("/api/v1/trips/" + id).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(ok))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(v + 1))
                .andReturn().getResponse().getContentAsString();
        assertThat(((Number) com.jayway.jsonpath.JsonPath.read(body, "$.version")).intValue()).isEqualTo(v + 1);

        // zweiter Client arbeitet noch mit der alten Version → 409 statt stilles Überschreiben
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(ok.replace("Neu", "Alt")))
                .andExpect(status().isConflict());
        // ohne Version bleibt das bisherige Verhalten (Last-Writer-Wins)
        mvc.perform(put("/api/v1/trips/" + id).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Egal\"}"))
                .andExpect(status().isOk());
    }

    /**
     * API-Vertrag: Die OpenAPI-Beschreibung muss mit apps/backend/openapi.json übereinstimmen. Daraus erzeugt
     * das Frontend seine Typen (src/api/schema.d.ts). Nach API-Änderungen neu erzeugen mit
     * {@code OPENAPI_UPDATE=true ./mvnw verify} (und danach {@code npm run gen:api} im Frontend).
     */
    @Test
    void openApiSpecMatchesCommittedContract() throws Exception {
        String raw = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var cfg = com.jayway.jsonpath.Configuration.defaultConfiguration()
                .addOptions(com.jayway.jsonpath.Option.SUPPRESS_EXCEPTIONS);
        Object actual = com.jayway.jsonpath.JsonPath.using(cfg).parse(raw).delete("$.servers").json();

        java.nio.file.Path file = java.nio.file.Path.of("..", "openapi.json");
        if ("true".equals(System.getenv("OPENAPI_UPDATE"))) {
            java.nio.file.Files.writeString(file, raw);
            return;
        }
        assertThat(java.nio.file.Files.exists(file))
                .as("apps/backend/openapi.json fehlt – mit OPENAPI_UPDATE=true erzeugen").isTrue();
        Object committed = com.jayway.jsonpath.JsonPath.using(cfg)
                .parse(java.nio.file.Files.readString(file)).delete("$.servers").json();
        assertThat(actual)
                .as("OpenAPI-Beschreibung weicht von apps/backend/openapi.json ab – neu erzeugen (OPENAPI_UPDATE=true)")
                .isEqualTo(committed);
    }

    @Test
    void viewerMayReadButNotChange() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createTrip(owner, "Gemeinsam");
        invite(owner, id, viewer, "VIEWER");

        mvc.perform(get("/api/v1/trips/" + id).with(as(viewer))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/trips").with(as(viewer))).andExpect(jsonPath("$[0].id").value(id));

        // 403: der Betrachter sieht den Trip, darf aber nichts ändern
        mvc.perform(put("/api/v1/trips/" + id).with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Hack\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/trips/" + id + "/packing").with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Pass\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/trips/" + id).with(as(viewer))).andExpect(status().isForbidden());
    }

    @Test
    void ownerCannotBeDowngradedOrInvitedAsOwner() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        String id = createTrip(owner, "Rollen");

        mvc.perform(post("/api/v1/trips/" + id + "/participants").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"OWNER\"}".formatted(other)))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/v1/trips/" + id + "/participants").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"VIEWER\"}".formatted(owner)))
                .andExpect(status().isConflict());
    }

    @Test
    void expensesAreSplitToTheCentAndSettled() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        String id = createTrip(a, "Kosten");
        invite(a, id, b, "EDITOR");

        // a zahlt 100,00 für a und b (payerId fehlt → der Aufrufer zahlt)
        mvc.perform(post("/api/v1/trips/" + id + "/expenses").with(as(a))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00,\"description\":\"Hotel\",\"participants\":[\"%s\",\"%s\"]}"
                                .formatted(a, b)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payerId").value(a.toString()));

        mvc.perform(get("/api/v1/trips/" + id + "/expenses/settlements").with(as(b)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].from").value(b.toString()))
                .andExpect(jsonPath("$[0].to").value(a.toString()))
                .andExpect(jsonPath("$[0].amount").value(50.00));

        // Zahler und Beteiligte müssen Teilnehmer sein
        mvc.perform(post("/api/v1/trips/" + id + "/expenses").with(as(a))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10.00,\"participants\":[\"%s\"]}".formatted(UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void packingItemsCannotBeReachedThroughAnotherTrip() throws Exception {
        UUID owner = UUID.randomUUID();
        String tripOne = createTrip(owner, "Eins");
        String tripTwo = createTrip(owner, "Zwei");

        String itemJson = mvc.perform(post("/api/v1/trips/" + tripOne + "/packing").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Sonnencreme\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String itemId = itemJson.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mvc.perform(post("/api/v1/trips/" + tripTwo + "/packing/" + itemId + "/toggle").with(as(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/trips/" + tripOne + "/packing/" + itemId + "/toggle").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checked").value(true));
    }

    @Test
    void invalidInputIsAnsweredAsProblemDetail() throws Exception {
        UUID owner = UUID.randomUUID();

        // Bean Validation → 400 (feldgenau)
        mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Domänenregel (Ende vor Start) → 422
        mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"startDate\":\"2026-09-10\",\"endDate\":\"2026-09-01\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    /**
     * Outbox-Pattern: ein TripCreate erzeugt einen Outbox-Eintrag (gleiche TX);
     * der Relay stellt ihn zu und markiert ihn erst dann als published.
     */
    @Test
    void outboxRelayDeliversCreateEvent() throws Exception {
        createTrip(UUID.randomUUID(), "Relay-Test");

        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(outboxRepo.findAll().stream()
                        .anyMatch(e -> e.isPublished() && "TripCreated".equals(e.getType())))
                        .isTrue());
    }

    /**
     * Löschen eines Trips erzeugt TripDeleted. Der Relay stellt es prozessintern zu und die Handler
     * der Module räumen die abhängigen Daten mit auf – hier Sparplan, Unterkunfts-Optionen und Teilnehmer. Ein Event gilt
     * erst als published, wenn jeder zuständige Handler durch ist.
     */
    @Test
    void deletingATripRemovesDependentDataThroughEvents() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Weg damit");
        mvc.perform(post("/api/v1/trips/" + id + "/savings-plan").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetAmount\":1200,\"deadline\":\"2027-04-30\",\"currency\":\"EUR\"}"))
                .andExpect(status().isOk());
        createOption(owner, id, "{ \"name\": \"Alt und weg\", \"amount\": 100 }");
        UUID tripId = UUID.fromString(id);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM savings.savings_plans WHERE trip_id = ?",
                Long.class, tripId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM collaboration.participants WHERE trip_id = ?",
                Long.class, tripId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accommodation.accommodation_options WHERE trip_id = ?",
                Long.class, tripId)).isEqualTo(1);

        mvc.perform(delete("/api/v1/trips/" + id).with(as(owner))).andExpect(status().isNoContent());

        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(outboxRepo.findAll().stream()
                        .anyMatch(e -> e.isPublished() && "TripDeleted".equals(e.getType())
                                && tripId.equals(e.getAggregateId())))
                        .isTrue());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM savings.savings_plans WHERE trip_id = ?",
                Long.class, tripId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM collaboration.participants WHERE trip_id = ?",
                Long.class, tripId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accommodation.accommodation_options WHERE trip_id = ?",
                Long.class, tripId)).isZero();
    }

    // --- mögliche Zeiträume + Feiertage (#17) ---

    private String addPeriod(UUID user, String tripId, String start, String end, boolean preferred)
            throws Exception {
        String location = mvc.perform(post("/api/v1/trips/" + tripId + "/periods").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"%s\",\"endDate\":\"%s\",\"preferred\":%s}"
                                .formatted(start, end, preferred)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    @Test
    void ideasCollectSeveralPeriodsAndKeepExactlyOnePreferred() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createIdea(owner, "Portugal, irgendwann");
        UUID tripId = UUID.fromString(id);
        invite(owner, id, viewer, "VIEWER");

        // nur ein Name: kein Zeitraum, keine Möglichkeiten – aber in Übersicht und Detail
        mvc.perform(get("/api/v1/trips/" + id).with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(0)));
        mvc.perform(get("/api/v1/trips").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Portugal, irgendwann"))
                .andExpect(jsonPath("$[0].periods", org.hamcrest.Matchers.hasSize(0)));

        // bevorzugter Zeitraum = Zeitraum der Idee
        String first = addPeriod(owner, id, "2027-06-12", "2027-06-18", true);
        String second = addPeriod(owner, id, "2027-07-03", "2027-07-10", false);
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-06-12"))
                .andExpect(jsonPath("$.endDate").value("2027-06-18"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$.periods[?(@.preferred == true)].id",
                        org.hamcrest.Matchers.contains(first)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM trips.trip_period_options WHERE trip_id = ?",
                Long.class, tripId)).isEqualTo(2);

        // ungültige Eingaben und fehlende Rechte
        mvc.perform(post("/api/v1/trips/" + id + "/periods").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2027-06-12\",\"endDate\":\"2027-06-18\",\"preferred\":false}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("schon als Möglichkeit")));
        mvc.perform(post("/api/v1/trips/" + id + "/periods").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2027-07-10\",\"endDate\":\"2027-07-03\",\"preferred\":false}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/v1/trips/" + id + "/periods").with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2027-08-01\",\"endDate\":\"2027-08-08\",\"preferred\":false}"))
                .andExpect(status().isForbidden());

        // ein anderer wird bevorzugt: die Idee folgt
        mvc.perform(put("/api/v1/trips/" + id + "/periods/" + second).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferred\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-07-03"))
                .andExpect(jsonPath("$.periods[?(@.preferred == true)].id",
                        org.hamcrest.Matchers.contains(second)));
        mvc.perform(put("/api/v1/trips/" + id + "/periods/" + UUID.randomUUID()).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferred\":true}"))
                .andExpect(status().isNotFound());

        // der nicht bevorzugte fällt weg, dann auch die Markierung: keine Idee ohne bevorzugten Zeitraum mit Datum
        mvc.perform(delete("/api/v1/trips/" + id + "/periods/" + first).with(as(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(put("/api/v1/trips/" + id + "/periods/" + second).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferred\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.periods[?(@.preferred == true)].id", org.hamcrest.Matchers.empty()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM trips.trip_period_options WHERE trip_id = ?",
                Long.class, tripId)).isEqualTo(1);

        // Zeitraum der Idee ändern: wird der bevorzugte Zeitraum, die Alternative bleibt
        putTrip(owner, id, "{\"title\":\"Portugal, irgendwann\",\"startDate\":\"2027-08-01\",\"endDate\":\"2027-08-08\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-08-01"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$.periods[?(@.preferred == true)].startDate",
                        org.hamcrest.Matchers.contains("2027-08-01")));

        // reservieren behält die Alternativen, festlegen lässt sie entfallen
        changeStatus(owner, id, "RESERVED");
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(2)));
        changeStatus(owner, id, "PLANNED");
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(0)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM trips.trip_period_options WHERE trip_id = ?",
                Long.class, tripId)).isZero();
        mvc.perform(post("/api/v1/trips/" + id + "/periods").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2027-09-01\",\"endDate\":\"2027-09-08\",\"preferred\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Ideen und reservierten")));
    }

    @Test
    void reservingPicksOneOfTheCollectedPeriodsAndTheReservationMayMove() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createIdea(owner, "Norwegen, irgendwann");
        invite(owner, id, viewer, "VIEWER");
        String first = addPeriod(owner, id, "2027-03-03", "2027-03-15", true);
        String second = addPeriod(owner, id, "2027-03-31", "2027-04-09", false);

        // nur Zeiträume der Reise, und nur beim Reservieren wird einer mitgegeben
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\",\"periodId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PLANNED\",\"periodId\":\"" + second + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("nur beim Reservieren")));

        // Reservieren für den zweiten Zeitraum: er wird Start und Ende, der erste bleibt als Alternative
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\",\"periodId\":\"" + second + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.startDate").value("2027-03-31"))
                .andExpect(jsonPath("$.endDate").value("2027-04-09"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$.periods[?(@.preferred == true)].id",
                        org.hamcrest.Matchers.contains(second)));

        // der reservierte Zeitraum gilt bei allen Beteiligten als belegt: Zuschauer sieht Status und Zeitraum
        mvc.perform(get("/api/v1/trips/" + id).with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.startDate").value("2027-03-31"));
        mvc.perform(get("/api/v1/trips").with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].status",
                        org.hamcrest.Matchers.contains("RESERVED")));

        // ein anderer wird bevorzugt: die Reservierung wandert mit; ohne Zeitraum geht es nicht
        mvc.perform(put("/api/v1/trips/" + id + "/periods/" + first).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferred\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-03-03"));
        mvc.perform(delete("/api/v1/trips/" + id + "/periods/" + first).with(as(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("nicht entfernen")));
        mvc.perform(put("/api/v1/trips/" + id + "/periods/" + first).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferred\":false}"))
                .andExpect(status().isConflict());

        // festlegen: der reservierte Zeitraum wird Start und Ende, die übrigen Möglichkeiten entfallen
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PLANNED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-03-03"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(0)));

        // aufheben und erneut reservieren: jederzeit, ohne Datenverlust
        changeStatus(owner, id, "RESERVED");
        changeStatus(owner, id, "IDEA");
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2027-03-03"))
                .andExpect(jsonPath("$.endDate").value("2027-03-15"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.periods[0].preferred").value(true));
        // zurück von „festgelegt“ zu „reserviert“: der Zeitraum der Reise ist wieder der bevorzugte
        changeStatus(owner, id, "RESERVED");
        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.startDate").value("2027-03-03"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.periods[0].preferred").value(true));
    }

    @Test
    void tripCreatedWithAPeriodStoresItAsPreferredOption() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = createTrip(owner, "Lissabon im September");

        mvc.perform(get("/api/v1/trips/" + id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2026-08-01"))
                .andExpect(jsonPath("$.periods", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.periods[0].preferred").value(true))
                .andExpect(jsonPath("$.periods[0].endDate").value("2026-08-14"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM trips.trip_period_options WHERE trip_id = ?",
                Long.class, UUID.fromString(id))).isEqualTo(1);
    }

    @Test
    void holidaysAreServedPerStateAndValidateTheirParameters() throws Exception {
        UUID user = UUID.randomUUID();
        // Mai 2027 in NRW: Tag der Arbeit, Pfingstmontag (bundesweit) + Fronleichnam (nw)
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2027-05-01").param("to", "2027-05-31").param("subdivision", "nw"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].date", org.hamcrest.Matchers.contains(
                        "2027-05-01", "2027-05-06", "2027-05-17", "2027-05-27")))
                .andExpect(jsonPath("$[?(@.date == '2027-05-17')].name",
                        org.hamcrest.Matchers.contains("Pfingstmontag")));
        // bundesweit: ohne Fronleichnam
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2027-05-01").param("to", "2027-05-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].date", org.hamcrest.Matchers.contains("2027-05-01", "2027-05-06", "2027-05-17")))
                .andExpect(jsonPath("$[*].date", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("2027-05-27"))));
        // über Jahresgrenzen, aufsteigend
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2027-12-24").param("to", "2028-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].date", org.hamcrest.Matchers.contains(
                        "2027-12-25", "2027-12-26", "2028-01-01")));
        // ungültige Parameter
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2027-05-01").param("to", "2027-05-31").param("subdivision", "xx"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Bundesland")));
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2027-05-31").param("to", "2027-05-01"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/holidays").with(as(user))
                        .param("from", "2026-01-01").param("to", "2027-12-31"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/holidays").param("from", "2027-05-01").param("to", "2027-05-31"))
                .andExpect(status().isUnauthorized());
    }

    // --- Unterkunfts-Optionen (#19) ---

    @Test
    void accommodationOptionsAreCollectedComparedAndBooked() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID editor = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createIdea(owner, "Norwegen im Sommer");
        invite(owner, id, editor, "EDITOR");
        invite(owner, id, viewer, "VIEWER");

        // OWNER erfasst eine Option: Preis je Nacht, 3 Nächte, Währung = Reiserwährung
        String fjordhus = createOption(owner, id, """
                { "name": "Fjordhus", "placeName": "Bergen", "latitude": 60.39, "longitude": 5.32,
                  "link": "https://example.test/fjordhus", "amount": 120, "priceUnit": "PER_NIGHT", "nights": 3,
                  "freeCancellationUntil": "2027-05-01", "cancellationTerms": "20 % bis 30 Tage vorher",
                  "board": "BREAKFAST", "notes": "Meerblick",
                  "stay": { "checkInDate": "2027-05-20", "checkInTime": "15:00", "checkOutDate": "2027-05-23",
                            "checkOutTime": "11:00", "address": "Strandweg 1, Alvor", "bookingReference": "AB-4711" } }""");
        JsonNode first = getOption(owner, id, fjordhus);
        assertThat(first.get("status").asText()).isEqualTo("WATCHING");
        assertThat(first.get("position").asInt()).isEqualTo(1);
        assertThat(first.get("currency").asText()).isEqualTo("EUR");
        assertThat(first.get("exchangeRate").decimalValue()).isEqualByComparingTo("1");
        assertThat(first.get("pricePerNight").decimalValue()).isEqualByComparingTo("120");
        assertThat(first.get("priceTotal").decimalValue()).isEqualByComparingTo("360");
        assertThat(first.get("pricePerNightInTripCurrency").decimalValue()).isEqualByComparingTo("120");
        assertThat(first.get("priceTotalInTripCurrency").decimalValue()).isEqualByComparingTo("360");
        assertThat(first.get("tripCurrency").asText()).isEqualTo("EUR");
        assertThat(first.get("board").asText()).isEqualTo("BREAKFAST");
        assertThat(first.get("freeCancellationUntil").asText()).isEqualTo("2027-05-01");
        assertThat(first.get("stay").get("checkInDate").asText()).isEqualTo("2027-05-20");
        assertThat(LocalTime.parse(first.get("stay").get("checkInTime").asText())).isEqualTo(LocalTime.of(15, 0));
        assertThat(first.get("stay").get("bookingReference").asText()).isEqualTo("AB-4711");

        // EDITOR erfasst eine Option in Fremdwährung: mit dem erfassten Kurs in Reiserwährung umgerechnet
        String hytte = createOption(editor, id, """
                { "name": "Hyttelaget", "amount": 4500, "priceUnit": "TOTAL", "nights": 3,
                  "currency": "NOK", "exchangeRate": 0.085 }""");
        JsonNode second = getOption(editor, id, hytte);
        assertThat(second.get("currency").asText()).isEqualTo("NOK");
        assertThat(second.get("exchangeRate").decimalValue()).isEqualByComparingTo("0.085");
        assertThat(second.get("pricePerNight").decimalValue()).isEqualByComparingTo("1500");
        assertThat(second.get("priceTotal").decimalValue()).isEqualByComparingTo("4500");
        assertThat(second.get("pricePerNightInTripCurrency").decimalValue()).isEqualByComparingTo("127.50");
        assertThat(second.get("priceTotalInTripCurrency").decimalValue()).isEqualByComparingTo("382.50");
        assertThat(second.get("board").asText()).isEqualTo("NONE");
        assertThat(second.get("position").asInt()).isEqualTo(2);
        assertThat(second.get("stay").get("checkInDate").isNull()).isTrue();

        // alle Teilnehmer lesen
        mvc.perform(get(options(id)).with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Fjordhus"))
                .andExpect(jsonPath("$[0].tripId").value(id))
                .andExpect(jsonPath("$[1].name").value("Hyttelaget"));

        // VIEWER sieht, ändert aber nichts
        mvc.perform(post(options(id)).with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Nicht erlaubt\" }"))
                .andExpect(status().isForbidden());
        mvc.perform(put(options(id) + "/" + fjordhus).with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Nicht erlaubt\" }"))
                .andExpect(status().isForbidden());
        mvc.perform(post(options(id) + "/" + fjordhus + "/status").with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"status\": \"BOOKED\" }"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(options(id) + "/" + fjordhus).with(as(viewer)))
                .andExpect(status().isForbidden());

        // Fremdwährung ohne Kurs: 422 (Fachregel); leerer Name, unrealistische Koordinaten: 400 (Bean Validation)
        mvc.perform(post(options(id)).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Ohne Kurs\", \"amount\": 100, \"currency\": \"USD\" }"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Kurs")));
        mvc.perform(post(options(id)).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"   \" }"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Der Name der Unterkunft fehlt.")));
        mvc.perform(post(options(id)).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Mittelpunkt der Erde\", \"latitude\": 95 }"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Breitengrad")));
        mvc.perform(get(options(id)).with(as(owner))).andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(2)));

        // Status: Favorit, dann gebucht
        setOptionStatus(editor, id, fjordhus, "FAVORITE");
        setOptionStatus(editor, id, fjordhus, "BOOKED");
        assertThat(getOption(owner, id, fjordhus).get("status").asText()).isEqualTo("BOOKED");

        // Eine gebuchte Option ist eine Unterkunft der Reise: Nur mit ihr lässt sich die Reise buchen
        String period = addPeriod(owner, id, "2027-05-20", "2027-05-27", true);
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\",\"periodId\":\"" + period + "\"}"))
                .andExpect(status().isOk());
        changeStatus(owner, id, "PLANNED");
        setOptionStatus(owner, id, fjordhus, "FAVORITE");
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BOOKED\"}"))
                // fehlende Voraussetzung = ungültige Eingabe (422), wie in statusModelIsEnforced
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Unterkunft")));
        setOptionStatus(owner, id, fjordhus, "BOOKED");
        changeStatus(owner, id, "BOOKED");

        // Gebuchte Optionen gehören zur Reise: nicht löschbar, Details ersetzbar
        mvc.perform(delete(options(id) + "/" + fjordhus).with(as(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("gebucht")));
        String replacedBody = mvc.perform(put(options(id) + "/" + fjordhus).with(as(editor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Fjordhus Cabin\", \"amount\": 130, \"priceUnit\": \"PER_NIGHT\", \"nights\": 4,"
                                + " \"stay\": { \"checkInDate\": \"2027-05-20\", \"checkOutDate\": \"2027-05-24\" } }"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode replaced = JSON.readTree(replacedBody);
        assertThat(replaced.get("name").asText()).isEqualTo("Fjordhus Cabin");
        assertThat(replaced.get("status").asText()).isEqualTo("BOOKED");
        assertThat(replaced.get("createdAt").asText()).isEqualTo(first.get("createdAt").asText());
        assertThat(replaced.get("priceTotalInTripCurrency").decimalValue()).isEqualByComparingTo("520");
        assertThat(replaced.get("position").asInt()).isEqualTo(1);
        assertThat(replaced.get("stay").get("checkOutDate").asText()).isEqualTo("2027-05-24");

        // Nach einer Stornierung: Status zurück, dann löschen
        setOptionStatus(owner, id, fjordhus, "DISCARDED");
        mvc.perform(delete(options(id) + "/" + fjordhus).with(as(editor)))
                .andExpect(status().isNoContent());
        mvc.perform(get(options(id)).with(as(owner)))
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Hyttelaget"));

        // Optionen einer anderen Reise gelten als nicht vorhanden
        String other = createIdea(owner, "Anderes Ziel");
        mvc.perform(put(options(other) + "/" + hytte).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Fremd\" }"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(options(other) + "/" + hytte).with(as(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(get(options(id)).with(as(owner)))
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)));
    }

    @Test
    void bookedStaysNeedDatesInTheTripPeriodWithoutOverlapsAndKeepTheirOrder() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        String id = createIdea(owner, "Portugal 2027");
        invite(owner, id, viewer, "VIEWER");
        String period = addPeriod(owner, id, "2027-05-20", "2027-05-27", true);
        mvc.perform(post("/api/v1/trips/" + id + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESERVED\",\"periodId\":\"" + period + "\"}"))
                .andExpect(status().isOk());

        // Gebucht braucht Check-in und Check-out – sonst ist nicht klar, welche Unterkunft wann gilt
        String casa = createOption(owner, id, "{ \"name\": \"Casa da Praia\" }");
        mvc.perform(post(options(id) + "/" + casa + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Check-in und Check-out")));
        assertThat(getOption(owner, id, casa).get("status").asText()).isEqualTo("WATCHING");

        // Vor dem Reisezeitraum: 422, der Hinweis nennt den Zeitraum der Reise
        putOption(owner, id, casa, "{ \"name\": \"Casa da Praia\", \"amount\": 900, \"priceUnit\": \"TOTAL\", \"nights\": 3,"
                + " \"stay\": { \"checkInDate\": \"2027-05-18\", \"checkOutDate\": \"2027-05-23\" } }")
                .andExpect(status().isOk());
        mvc.perform(post(options(id) + "/" + casa + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Reisezeitraum")))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("20.05.2027 bis 27.05.2027")));

        // Mit Zeitraum, Adresse, Buchungsreferenz und Kontakt: gebucht. Zahlungsfristen gibt es an der
        // Unterkunft nicht mehr – An- und Restzahlung leben im Budget (Kostenposition mit Bezug).
        putOption(owner, id, casa, """
                { "name": "Casa da Praia", "amount": 900, "priceUnit": "TOTAL", "nights": 3,
                  "stay": { "checkInDate": "2027-05-20", "checkInTime": "15:00", "checkOutDate": "2027-05-23",
                            "checkOutTime": "11:00", "address": "Rua do Mar 12, Alvor", "bookingReference": "AB-4711",
                            "contactName": "Ana Costa", "contactPhone": "+351 123 456", "contactEmail": "ana@example.test" } }""")
                .andExpect(status().isOk());
        mvc.perform(post(options(id) + "/" + casa + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stay.checkInDate").value("2027-05-20"));
        JsonNode booked = getOption(owner, id, casa);
        assertThat(booked.get("position").asInt()).isEqualTo(1);
        assertThat(booked.get("stay").get("address").asText()).isEqualTo("Rua do Mar 12, Alvor");
        assertThat(booked.get("stay").get("bookingReference").asText()).isEqualTo("AB-4711");
        assertThat(booked.get("stay").get("contactName").asText()).isEqualTo("Ana Costa");
        assertThat(booked.get("stay").get("contactEmail").asText()).isEqualTo("ana@example.test");
        assertThat(booked.get("stay").has("depositAmount")).as("keine Zahlungsfelder an der Unterkunft").isFalse();
        assertThat(LocalTime.parse(booked.get("stay").get("checkOutTime").asText())).isEqualTo(LocalTime.of(11, 0));

        // Überschneidung mit der gebuchten Unterkunft: 422, der Hinweis nennt sie
        String tavira = createOption(owner, id, """
                { "name": "Tavira Guesthouse", "amount": 240, "priceUnit": "PER_NIGHT", "nights": 2,
                  "stay": { "checkInDate": "2027-05-22", "checkOutDate": "2027-05-25" } }""");
        mvc.perform(post(options(id) + "/" + tavira + "/status").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BOOKED\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Casa da Praia")));
        assertThat(getOption(owner, id, tavira).get("status").asText()).isEqualTo("WATCHING");

        // Am selben Tag aus- und einchecken ist keine Überschneidung
        putOption(owner, id, tavira, """
                { "name": "Tavira Guesthouse", "amount": 240, "priceUnit": "PER_NIGHT", "nights": 2,
                  "stay": { "checkInDate": "2027-05-23", "checkInTime": "15:00", "checkOutDate": "2027-05-27",
                            "checkOutTime": "11:00" } }""")
                .andExpect(status().isOk());
        setOptionStatus(owner, id, tavira, "BOOKED");
        assertThat(getOption(owner, id, tavira).get("position").asInt()).isEqualTo(2);

        // Fachregeln (422) und Feldvalidierung (400) ändern nichts
        putOption(owner, id, tavira, "{ \"name\": \"Tavira Guesthouse\", \"stay\": { \"checkInDate\": \"2027-05-23\" } }")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Check-in und Check-out")));
        putOption(owner, id, tavira, "{ \"name\": \"Tavira Guesthouse\", \"stay\": { \"checkInTime\": \"25:00\" } }")
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Check-in-Uhrzeit")));
        putOption(owner, id, tavira,
                "{ \"name\": \"Tavira Guesthouse\", \"stay\": { \"contactPhone\": \"" + "x".repeat(41) + "\" } }")
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Telefonnummer")));
        assertThat(getOption(owner, id, tavira).get("amount").decimalValue()).isEqualByComparingTo("240");

        // Umsortieren: OWNER/EDITOR; die Reihenfolge bleibt gespeichert
        mvc.perform(put(options(id) + "/order").with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[\"" + tavira + "\",\"" + casa + "\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(options(id) + "/order").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[\"" + tavira + "\",\"" + casa + "\"]}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(options(id)).with(as(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Tavira Guesthouse"))
                .andExpect(jsonPath("$[0].position").value(1))
                .andExpect(jsonPath("$[1].name").value("Casa da Praia"))
                .andExpect(jsonPath("$[1].position").value(2));

        // Die Reihenfolge muss genau die Optionen der Reise enthalten
        mvc.perform(put(options(id) + "/order").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[\"" + casa + "\",\"" + casa + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Reihenfolge")));
        mvc.perform(put(options(id) + "/order").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[\"" + casa + "\",\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(put(options(id) + "/order").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optionIds\":[]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(options(id)).with(as(owner)))
                .andExpect(jsonPath("$[0].name").value("Tavira Guesthouse"))
                .andExpect(jsonPath("$[1].name").value("Casa da Praia"));
    }

    private org.springframework.test.web.servlet.ResultActions putOption(UUID user, String tripId, String optionId,
                                                                          String json) throws Exception {
        return mvc.perform(put(options(tripId) + "/" + optionId).with(as(user))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String options(String tripId) {
        return "/api/v1/trips/" + tripId + "/accommodation-options";
    }

    private String createOption(UUID user, String tripId, String json) throws Exception {
        String body = mvc.perform(post(options(tripId)).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return JSON.readTree(body).get("id").asText();
    }

    private JsonNode getOption(UUID user, String tripId, String optionId) throws Exception {
        String body = mvc.perform(get(options(tripId)).with(as(user)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        for (JsonNode option : JSON.readTree(body)) {
            if (option.get("id").asText().equals(optionId)) {
                return option;
            }
        }
        throw new AssertionError("Option " + optionId + " fehlt in der Liste von Trip " + tripId);
    }

    private void setOptionStatus(UUID user, String tripId, String optionId, String status) throws Exception {
        mvc.perform(post(options(tripId) + "/" + optionId + "/status").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + status + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status));
    }
}
