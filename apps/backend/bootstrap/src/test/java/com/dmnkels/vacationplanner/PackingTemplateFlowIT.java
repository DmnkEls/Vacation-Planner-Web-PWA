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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Packlisten-Vorlagen (#50, ADR-0026) gegen die echte Datenbank: anlegen, pflegen, an Reisen anhängen
 * (Kopien ohne Doppelte), aus einer Packliste ableiten, „Standard für neue Reisen“, Rechte und Datenschutz.
 */
@Testcontainers
@SpringBootTest
class PackingTemplateFlowIT {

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

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TEMPLATES = "/api/v1/packing/templates";

    @Autowired
    WebApplicationContext ctx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx)
                .apply(springSecurity())
                .build();
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    // --- Helfer ---

    private String createTrip(UUID owner, String title) throws Exception {
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"%s\"}".formatted(title)))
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

    private String createTemplate(UUID user, String name) throws Exception {
        String body = mvc.perform(post(TEMPLATES).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\"}".formatted(name)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.items").isEmpty())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asText();
    }

    private String addItem(UUID user, String templateId, String text) throws Exception {
        String body = mvc.perform(post(TEMPLATES + "/" + templateId + "/items").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"%s\"}".formatted(text)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value(text))
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asText();
    }

    private List<String> textsOfTrip(UUID user, String tripId) throws Exception {
        String body = mvc.perform(get("/api/v1/trips/" + tripId + "/packing").with(as(user)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> texts = new ArrayList<>();
        for (JsonNode item : JSON.readTree(body)) {
            texts.add(item.get("text").asText());
        }
        return texts;
    }

    // --- Vorlagen pflegen ---

    @Test
    void vorlageAnlegenUmbenennenUndLoeschen() throws Exception {
        UUID user = UUID.randomUUID();
        String id = createTemplate(user, "Wochenendtrip");

        mvc.perform(get(TEMPLATES).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].name").value("Wochenendtrip"));

        mvc.perform(put(TEMPLATES + "/" + id).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  Städtetrip \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Städtetrip"));

        mvc.perform(delete(TEMPLATES + "/" + id).with(as(user))).andExpect(status().isNoContent());
        mvc.perform(get(TEMPLATES).with(as(user))).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        // Ein zweites Mal löschen: gibt es nicht mehr → 404
        mvc.perform(delete(TEMPLATES + "/" + id).with(as(user))).andExpect(status().isNotFound());
    }

    @Test
    void eintraegePflegenUndUmsortieren() throws Exception {
        UUID user = UUID.randomUUID();
        String template = createTemplate(user, "Camping");
        String zelt = addItem(user, template, "Zelt");
        String schlafsack = addItem(user, template, "Schlafsack");
        String lampe = addItem(user, template, "Lampe");

        mvc.perform(get(TEMPLATES).with(as(user)))
                .andExpect(jsonPath("$[0].items[*].text").value(contains("Zelt", "Schlafsack", "Lampe")))
                .andExpect(jsonPath("$[0].items[*].position").value(contains(0, 1, 2)));

        mvc.perform(put(TEMPLATES + "/" + template + "/items/" + zelt).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"  kleines   Zelt \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(zelt))
                .andExpect(jsonPath("$.text").value("kleines Zelt"))
                .andExpect(jsonPath("$.position").value(0));

        mvc.perform(put(TEMPLATES + "/" + template + "/items/order").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemIds\":[\"%s\",\"%s\",\"%s\"]}".formatted(lampe, zelt, schlafsack)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].text").value(contains("Lampe", "kleines Zelt", "Schlafsack")))
                .andExpect(jsonPath("$[*].position").value(contains(0, 1, 2)));

        // Nach dem Laden ist die Reihenfolge noch da
        mvc.perform(get(TEMPLATES).with(as(user)))
                .andExpect(jsonPath("$[0].items[0].id").value(lampe))
                .andExpect(jsonPath("$[0].items[1].text").value("kleines Zelt"));

        mvc.perform(delete(TEMPLATES + "/" + template + "/items/" + zelt).with(as(user)))
                .andExpect(status().isNoContent());
        mvc.perform(get(TEMPLATES).with(as(user)))
                .andExpect(jsonPath("$[0].items[*].text").value(contains("Lampe", "Schlafsack")))
                .andExpect(jsonPath("$[0].items[1].position").value(1));
    }

    // --- Anhängen ---

    @Test
    void anhaengenKopiertOhneDoppelte() throws Exception {
        UUID user = UUID.randomUUID();
        String template = createTemplate(user, "Camping");
        addItem(user, template, "Pass");
        addItem(user, template, "Sonnencreme");
        String trip = createTrip(user, "Italien");
        mvc.perform(post("/api/v1/trips/" + trip + "/packing").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"pass\"}"))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates/" + template).with(as(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].text").value("Sonnencreme"))
                .andExpect(jsonPath("$[0].checked").value(false))
                .andExpect(jsonPath("$[0].position").value(1));

        assertThat(textsOfTrip(user, trip)).containsExactly("pass", "Sonnencreme");

        // Nochmal anhängen: alles schon da, nichts passiert
        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates/" + template).with(as(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$").isEmpty());
        assertThat(textsOfTrip(user, trip)).containsExactly("pass", "Sonnencreme");
    }

    @Test
    void dieselbeVorlageAnZweiReisenBleibtUnabhaengig() throws Exception {
        UUID user = UUID.randomUUID();
        String template = createTemplate(user, "Camping");
        addItem(user, template, "Zelt");
        String tripA = createTrip(user, "A");
        String tripB = createTrip(user, "B");

        String createdA = mvc.perform(post("/api/v1/trips/" + tripA + "/packing/templates/" + template).with(as(user)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String itemA = JSON.readTree(createdA).get(0).get("id").asText();

        mvc.perform(post("/api/v1/trips/" + tripA + "/packing/" + itemA + "/toggle").with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checked").value(true));

        mvc.perform(get("/api/v1/trips/" + tripA + "/packing").with(as(user)))
                .andExpect(jsonPath("$[0].checked").value(true));
        mvc.perform(get("/api/v1/trips/" + tripB + "/packing").with(as(user)))
                .andExpect(jsonPath("$").isEmpty());

        mvc.perform(post("/api/v1/trips/" + tripB + "/packing/templates/" + template).with(as(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].checked").value(false));

        // Vorlage löschen verändert keine Reise
        mvc.perform(delete(TEMPLATES + "/" + template).with(as(user))).andExpect(status().isNoContent());
        assertThat(textsOfTrip(user, tripA)).containsExactly("Zelt");
        assertThat(textsOfTrip(user, tripB)).containsExactly("Zelt");
        mvc.perform(get("/api/v1/trips/" + tripA + "/packing").with(as(user)))
                .andExpect(jsonPath("$[0].checked").value(true));
    }

    @Test
    void ausPacklisteAbleiten() throws Exception {
        UUID user = UUID.randomUUID();
        String trip = createTrip(user, "Italien");
        for (String text : List.of("Pass", "pass", "Sonnencreme")) {
            mvc.perform(post("/api/v1/trips/" + trip + "/packing").with(as(user))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"%s\"}".formatted(text)))
                    .andExpect(status().isCreated());
        }

        String body = mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Handgepäck\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Handgepäck"))
                .andExpect(jsonPath("$.items[*].text").value(contains("Pass", "Sonnencreme")))
                .andReturn().getResponse().getContentAsString();
        String template = JSON.readTree(body).get("id").asText();

        mvc.perform(get(TEMPLATES).with(as(user)))
                .andExpect(jsonPath("$[0].id").value(template))
                .andExpect(jsonPath("$[0].items[*].position").value(contains(0, 1)));
    }

    // --- Standard für neue Reisen ---

    @Test
    void standardVorlagenBefuellenNeueReisen() throws Exception {
        UUID user = UUID.randomUUID();
        String a = createTemplate(user, "A");
        addItem(user, a, "Zelt");
        String b = createTemplate(user, "B");
        addItem(user, b, "Schlafsack");
        addItem(user, b, "zelt"); // steht in A auch – in der Packliste nur einmal (B kommt zuerst)

        mvc.perform(get(TEMPLATES + "/settings").with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultTemplateIds").isEmpty());

        mvc.perform(put(TEMPLATES + "/settings").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"defaultTemplateIds\":[\"%s\",\"%s\"]}".formatted(b, a)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultTemplateIds").value(contains(b, a)));
        mvc.perform(get(TEMPLATES + "/settings").with(as(user)))
                .andExpect(jsonPath("$.defaultTemplateIds").value(contains(b, a)));

        String trip = createTrip(user, "Neu");
        // B zuerst (Reihenfolge der Einstellung), danach A – „Zelt" aus A fällt weg, weil „zelt" schon da ist
        assertThat(textsOfTrip(user, trip)).containsExactly("Schlafsack", "zelt");

        // Andere Nutzer bekommen nichts mit
        UUID other = UUID.randomUUID();
        String otherTrip = createTrip(other, "Ohne");
        assertThat(textsOfTrip(other, otherTrip)).isEmpty();

        // Einstellung leeren → die nächste Reise startet ohne Einträge
        mvc.perform(put(TEMPLATES + "/settings").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"defaultTemplateIds\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultTemplateIds").isEmpty());
        assertThat(textsOfTrip(user, createTrip(user, "Noch eine"))).isEmpty();

        // Eine gelöschte Standard-Vorlage fällt aus der Einstellung, ohne die Reise zu berühren
        mvc.perform(put(TEMPLATES + "/settings").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"defaultTemplateIds\":[\"%s\"]}".formatted(a)))
                .andExpect(status().isOk());
        mvc.perform(delete(TEMPLATES + "/" + a).with(as(user))).andExpect(status().isNoContent());
        mvc.perform(get(TEMPLATES + "/settings").with(as(user)))
                .andExpect(jsonPath("$.defaultTemplateIds").isEmpty());
        assertThat(textsOfTrip(user, trip)).containsExactly("Schlafsack", "zelt");
    }

    // --- Rechte und Datenschutz ---

    @Test
    void betrachterSiehtNurRedakteurDarf() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        UUID editor = UUID.randomUUID();
        String template = createTemplate(owner, "Camping");
        addItem(owner, template, "Zelt");
        String trip = createTrip(owner, "Gemeinsam");
        invite(owner, trip, viewer, "VIEWER");
        invite(owner, trip, editor, "EDITOR");

        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates/" + template).with(as(viewer)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates").with(as(viewer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Kopie\"}"))
                .andExpect(status().isForbidden());

        // Ein Redakteor hängt seine eigene Vorlage an – nicht die des Owners (die gibt es für ihn nicht)
        String editorTemplate = createTemplate(editor, "Werkzeug");
        addItem(editor, editorTemplate, "Multitool");
        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates/" + editorTemplate).with(as(editor)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].text").value("Multitool"));
        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates/" + template).with(as(editor)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/trips/" + trip + "/packing/templates").with(as(editor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ausflug\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[*].text").value(contains("Multitool")));
    }

    @Test
    void vorlagenSindPrivat() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        String template = createTemplate(owner, "Geheim");
        addItem(owner, template, "Reisepass");

        mvc.perform(get(TEMPLATES).with(as(other))).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(put(TEMPLATES + "/" + template).with(as(other))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Meins\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post(TEMPLATES + "/" + template + "/items").with(as(other))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(TEMPLATES + "/" + template).with(as(other))).andExpect(status().isNotFound());
        mvc.perform(put(TEMPLATES + "/settings").with(as(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"defaultTemplateIds\":[\"" + template + "\"]}"))
                .andExpect(status().isNotFound());
        mvc.perform(get(TEMPLATES + "/settings").with(as(other)))
                .andExpect(jsonPath("$.defaultTemplateIds").isEmpty());

        mvc.perform(get(TEMPLATES).with(as(owner)))
                .andExpect(jsonPath("$[0].name").value("Geheim"))
                .andExpect(jsonPath("$[0].items[0].text").value("Reisepass"));
    }

    // --- Eingaben ---

    @Test
    void ungültigeEingabenWerdenAbgelehnt() throws Exception {
        UUID user = UUID.randomUUID();

        mvc.perform(post(TEMPLATES).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(TEMPLATES).with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + "x".repeat(81) + "\"}"))
                .andExpect(status().isBadRequest());

        String template = createTemplate(user, "Camping");
        addItem(user, template, "Zelt");
        mvc.perform(post(TEMPLATES + "/" + template + "/items").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" zelt \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("schon in der Vorlage")));
        mvc.perform(put(TEMPLATES + "/" + template + "/items/order").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"itemIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Reihenfolge")));
        mvc.perform(post("/api/v1/trips/00000000-0000-0000-0000-000000000000/packing/templates/" + template)
                        .with(as(user))).andExpect(status().isNotFound());
        // Reihenfolge „items/order“ ist ein eigener Pfad, nicht die ID „order“
        mvc.perform(put(TEMPLATES + "/" + template + "/items/order").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }
}
