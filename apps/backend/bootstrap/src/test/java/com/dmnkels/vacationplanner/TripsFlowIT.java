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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-End-Fluss gegen eine echte PostgreSQL (Testcontainers): Flyway migriert,
 * Trip wird per HTTP angelegt, gelesen, geändert, veröffentlicht und gelöscht.
 *
 * <p>MockMvc wird manuell am WebApplicationContext aufgesetzt, damit kein
 * {@code @AutoConfigureMockMvc} nötig ist (versionsrobuster).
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
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
    }

    @Test
    void healthEndpointIsUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void createReadUpdatePublishDeleteTrip() throws Exception {
        String organizer = UUID.randomUUID().toString();
        String createBody = """
                {
                  "title": "Italien 2026",
                  "destination": "Rom",
                  "startDate": "2026-08-01",
                  "endDate": "2026-08-14",
                  "currency": "EUR",
                  "organizerId": "%s"
                }
                """.formatted(organizer);

        String location = mvc.perform(post("/api/v1/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getHeader("Location");

        String id = location.substring(location.lastIndexOf('/') + 1);

        mvc.perform(get("/api/v1/trips"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON));

        mvc.perform(get("/api/v1/trips/" + id))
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
        mvc.perform(put("/api/v1/trips/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Italien & Toskana 2026"))
                .andExpect(jsonPath("$.paymentTerms.depositAmount").value(300.00));

        mvc.perform(post("/api/v1/trips/" + id + "/publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mvc.perform(get("/api/v1/trips/" + UUID.randomUUID()))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/trips/" + id))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/trips/" + id))
                .andExpect(status().isNotFound());
    }
}
