package com.dmnkels.vacationplanner;

import com.dmnkels.vacationplanner.activities.application.ActivityReminderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Erinnerungen an Ausflüge je Person (Mehr → Erinnerungen): Standard ist der Vortag um 20:00, die Einstellung gilt nur
 * für die eigene Person, eine Erinnerung kommt genau einmal, und die Uhrzeit ist eine volle Stunde.
 */
@Testcontainers
@SpringBootTest
class ReminderFlowIT {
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
        registry.add("app.activities.reminder-on-startup", () -> "false");
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    @Autowired
    ActivityReminderService reminders;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    @Test
    void standardIstAmVortagUm2000UndWirdNurEinmalGesendet() throws Exception {
        UUID owner = UUID.randomUUID();
        LocalDate day = LocalDate.of(2031, 4, 10);
        String trip = createTrip(owner, day);
        addExcursion(owner, trip, day);

        assertThat(deliveries(trip)).isZero();
        assertThat(runAt(day.minusDays(1), 19)).isZero(); // zu früh
        runAt(day.minusDays(1), 20);
        assertThat(deliveries(trip)).isEqualTo(1);
        runAt(day.minusDays(1), 20); // zweiter Lauf in derselben Stunde
        assertThat(deliveries(trip)).isEqualTo(1);
    }

    @Test
    void ausgeschalteteErinnerungKommtNicht() throws Exception {
        UUID owner = UUID.randomUUID();
        LocalDate day = LocalDate.of(2031, 5, 10);
        String trip = createTrip(owner, day);
        addExcursion(owner, trip, day);
        saveSettings("{\"enabled\":false,\"daysBefore\":1,\"remindAt\":\"20:00\"}", owner);

        runAt(day.minusDays(1), 20);
        assertThat(deliveries(trip)).isZero();
    }

    @Test
    void amAusflugsTagZuDerEingestelltenStunde() throws Exception {
        UUID owner = UUID.randomUUID();
        LocalDate day = LocalDate.of(2031, 6, 10);
        String trip = createTrip(owner, day);
        addExcursion(owner, trip, day);
        saveSettings("{\"enabled\":true,\"daysBefore\":0,\"remindAt\":\"07:00\"}", owner);

        runAt(day.minusDays(1), 7); // Vortag ist nicht mehr der Vorlauf
        assertThat(deliveries(trip)).isZero();
        runAt(day, 7);
        assertThat(deliveries(trip)).isEqualTo(1);
    }

    @Test
    void nurVolleStundenSindErlaubt() throws Exception {
        UUID owner = UUID.randomUUID();
        mvc.perform(put("/api/v1/reminder-settings").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"daysBefore\":1,\"remindAt\":\"20:30\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void standardwerteWerdenGeliefert() throws Exception {
        UUID owner = UUID.randomUUID();
        JsonNode settings = json(mvc.perform(get("/api/v1/reminder-settings").with(as(owner)))
                .andExpect(status().isOk()));
        assertThat(settings.get("enabled").asBoolean()).isTrue();
        assertThat(settings.get("daysBefore").asInt()).isEqualTo(1);
        assertThat(settings.get("remindAt").asText()).isEqualTo("20:00");
    }

    private int runAt(LocalDate date, int hour) {
        return reminders.sendDue(ZonedDateTime.of(date, LocalTime.of(hour, 0), BERLIN));
    }

    private long deliveries(String trip) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM activities.reminder_delivery WHERE trip_id = ?",
                Long.class, UUID.fromString(trip));
        return count == null ? 0 : count;
    }

    private void saveSettings(String body, UUID user) throws Exception {
        mvc.perform(put("/api/v1/reminder-settings").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private String createTrip(UUID owner, LocalDate day) throws Exception {
        String body = "{\"title\":\"Madeira\",\"destination\":\"Funchal\",\"startDate\":\"%s\",\"endDate\":\"%s\",\"currency\":\"EUR\"}"
                .formatted(day.minusDays(3), day.plusDays(3));
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private void addExcursion(UUID owner, String trip, LocalDate day) throws Exception {
        mvc.perform(post("/api/v1/trips/" + trip + "/activities").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"%s\",\"startTime\":\"09:00\",\"title\":\"Fjordkurs\",\"category\":\"EXCURSION\"}"
                                .formatted(day)))
                .andExpect(status().isCreated());
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private static JsonNode json(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
