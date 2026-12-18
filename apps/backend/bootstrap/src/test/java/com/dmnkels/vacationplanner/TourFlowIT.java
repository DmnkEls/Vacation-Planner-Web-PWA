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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Touren (Kategorie TOUR): Startpunkt, Stops in Reihenfolge und Endpunkt kommen unverändert zurück; wer die Kategorie
 * wechselt, verliert die Tour; mehr als 20 Stops werden abgelehnt.
 */
@Testcontainers
@SpringBootTest
class TourFlowIT {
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
        registry.add("app.activities.reminder-on-startup", () -> "false");
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    @Test
    void tourMitStartStopsUndEndeWirdGespeichertUndGelesen() throws Exception {
        UUID owner = UUID.randomUUID();
        String trip = createTrip(owner);
        String id = createTour(owner, trip, """
                {"date":"2031-04-12","startTime":"10:00","title":"Altstadt mit GetYourGuide","category":"TOUR",
                 "placeName":"Praça do Comércio",
                 "tour":{"endPlaceName":"Praça do Comércio","endLatitude":38.7075,"endLongitude":-9.1365,
                         "stops":[{"name":"Elevador de Santa Justa","time":"10:30","note":"Ticket vorab"},
                                  {"name":"Castelo de São Jorge","time":"11:30"}]}}
                """);

        JsonNode list = JSON.readTree(mvc.perform(get("/api/v1/trips/" + trip + "/activities").with(as(owner)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode tour = list.get(0).get("tour");
        assertThat(list.get(0).get("category").asText()).isEqualTo("TOUR");
        assertThat(list.get(0).get("placeName").asText()).isEqualTo("Praça do Comércio");
        assertThat(tour.get("endPlaceName").asText()).isEqualTo("Praça do Comércio");
        assertThat(tour.get("stops")).hasSize(2);
        assertThat(tour.get("stops").get(0).get("name").asText()).isEqualTo("Elevador de Santa Justa");
        assertThat(tour.get("stops").get(1).get("time").asText()).startsWith("11:30");

        // Wechsel zu einem Ausflug entfernt die Tour
        mvc.perform(put("/api/v1/trips/" + trip + "/activities/" + id).with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2031-04-12\",\"title\":\"Altstadt\",\"category\":\"EXCURSION\"}"))
                .andExpect(status().isOk());
        JsonNode after = JSON.readTree(mvc.perform(get("/api/v1/trips/" + trip + "/activities").with(as(owner)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(after.get(0).get("tour").isNull()).isTrue();
    }

    @Test
    void mehrAlsZwanzigStopsWerdenAbgelehnt() throws Exception {
        UUID owner = UUID.randomUUID();
        String trip = createTrip(owner);
        StringBuilder stops = new StringBuilder();
        for (int i = 0; i < 21; i++) {
            stops.append(i == 0 ? "" : ",").append("{\"name\":\"Stop ").append(i).append("\"}");
        }
        mvc.perform(post("/api/v1/trips/" + trip + "/activities").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2031-04-12\",\"title\":\"Zu lang\",\"category\":\"TOUR\",\"tour\":{\"stops\":["
                                + stops + "]}}"))
                .andExpect(status().isUnprocessableEntity());
    }

    private String createTrip(UUID owner) throws Exception {
        String body = "{\"title\":\"Lissabon\",\"destination\":\"Lissabon\",\"startDate\":\"2031-04-10\",\"endDate\":\"2031-04-16\",\"currency\":\"EUR\"}";
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private String createTour(UUID owner, String trip, String body) throws Exception {
        String response = mvc.perform(post("/api/v1/trips/" + trip + "/activities").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JSON.readTree(response).get("id").asText();
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }
}
