package com.dmnkels.vacationplanner;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.dmnkels.vacationplanner.messaging.OutboxJpaRepository;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-End-Fluss gegen eine echte PostgreSQL (Testcontainers) HINTER OAuth2 Resource
 * Server: jeder API-Aufruf braucht ein (gemocktes) JWT via {@code .with(jwt())}; der
 * Organisator wird aus dem Token-Sub gezogen. Health/Swagger bleiben öffentlich.
 */
@Testcontainers
@SpringBootTest
class TripsFlowIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("vacation")
            .withUsername("vacation")
            .withPassword("vacation");

    @Container
    static final GenericContainer<?> nats = new GenericContainer<>("nats:2.11-alpine")
            .withCommand("-js")
            .withExposedPorts(4222);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        // Outbox-Relay + notifications-Subscriber verbinden sich zum Test-NATS.
        registry.add("app.nats.url", () -> "nats://" + nats.getHost() + ":" + nats.getMappedPort(4222));
    }

    @Autowired
    OutboxJpaRepository outboxRepo;

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        // springSecurity() hängt die Security-FilterChain ein, damit .with(jwt())
        // korrekt authentifiziert und unauthorisierte Calls 401 liefern.
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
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
        // Keycloak 'sub' ist eine UUID; daher bekommt das Test-JWT eine UUID als Subject.
        java.util.UUID organizer = java.util.UUID.randomUUID();
        String createBody = """
                {
                  "title": "Italien 2026",
                  "destination": "Rom",
                  "startDate": "2026-08-01",
                  "endDate": "2026-08-14",
                  "currency": "EUR"
                }
                """;

        String location = mvc.perform(post("/api/v1/trips")
                        .with(jwt().jwt(jwt -> jwt.subject(organizer.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.organizerId").value(organizer.toString()))
                .andReturn().getResponse().getHeader("Location");

        String id = location.substring(location.lastIndexOf('/') + 1);

        mvc.perform(get("/api/v1/trips").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));

        mvc.perform(get("/api/v1/trips/" + id).with(jwt()))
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
        mvc.perform(put("/api/v1/trips/" + id).with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Italien & Toskana 2026"))
                .andExpect(jsonPath("$.paymentTerms.depositAmount").value(300.00));

        mvc.perform(post("/api/v1/trips/" + id + "/publish").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mvc.perform(get("/api/v1/trips/" + java.util.UUID.randomUUID()).with(jwt()))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/trips/" + id).with(jwt()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/trips/" + id).with(jwt()))
                .andExpect(status().isNotFound());
    }

    /**
     * Outbox-Pattern: ein TripCreate erzeugt einen Outbox-Eintrag (gleiche TX);
     * der Relay publiziert ihn an NATS und markiert ihn published (M3-Kern-Flow).
     */
    @Test
    void outboxRelayPublishesCreateEventToNats() throws Exception {
        String createBody = """
                { "title": "Relay-Test", "destination": "Oslo",
                  "startDate": "2026-11-01", "endDate": "2026-11-04", "currency": "EUR" }
                """;
        mvc.perform(post("/api/v1/trips")
                        .with(jwt().jwt(jwt -> jwt.subject(java.util.UUID.randomUUID().toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated());

        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(outboxRepo.findAll().stream()
                        .anyMatch(e -> e.isPublished() && "TripCreated".equals(e.getType())))
                        .isTrue());
    }
}
