package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.Sentences;
import com.dmnkels.vacationplanner.integrations.wiki.WikiService;
import com.dmnkels.vacationplanner.integrations.wiki.WikiSummary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.StreamSupport;

/**
 * Steckbriefe für Orte (#112), ohne Sprachmodell: die ersten Sätze der deutschen Wikipedia im Wortlaut, dazu Merkmale
 * und Besuchsdauer nach festen Regeln ({@link SightTraits}). Gibt es nur einen englischen Artikel, übersetzt das Modell
 * dessen erste Sätze ({@link TextTranslations}). Ohne Quelle keine Beschreibung.
 */
@Component
public class SightProfiles implements NoteMaker {

    public static final String KIND = "SIGHT";
    static final Duration KEEP = Duration.ofDays(180);
    static final int MAX_PER_REQUEST = 40;
    static final int MAX_DESCRIPTION = 320;
    /** So lange wartet das Vormerken auf Wikipedia, damit die App den Steckbrief gleich danach findet. */
    static final Duration WAIT = Duration.ofSeconds(4);
    public static final List<String> TRAITS = List.of("romantisch", "regentag", "ruhig", "lokal", "familie", "aussicht");
    public static final List<String> DURATIONS = List.of("unter 1 h", "1–3 h", "halber Tag");

    /** Vormerken aus der Liste der Orte. */
    public record SightProfileRequest(String id, String name, String category, String wikidata) {
    }

    /** Für die App. {@code status}: QUEUED, OK, EMPTY; {@code translated}: Beschreibung vom Modell aus dem Englischen übersetzt. */
    public record SightProfile(String id, String status, String description, List<String> traits, String duration,
                          String sourceUrl, boolean translated) {
    }

    private final NightNoteService notes;
    private final TextTranslations translations;
    private final WikiService wiki;
    private final ObjectMapper json;

    public SightProfiles(NightNoteService notes, TextTranslations translations, WikiService wiki, ObjectMapper json) {
        this.notes = notes;
        this.translations = translations;
        this.wiki = wiki;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public boolean needsModel() {
        return false;
    }

    public void request(List<SightProfileRequest> requests) {
        List<SightProfileRequest> some = requests.stream().limit(MAX_PER_REQUEST).toList();
        some.forEach(r -> {
            if (r == null || r.id() == null || !r.id().matches("(node|way|relation)/\\d{1,15}") || r.name() == null
                    || r.name().isBlank()) {
                throw new IllegalArgumentException("Ort mit OSM-Kennung (z. B. node/123) und Name angeben.");
            }
            ObjectNode input = json.createObjectNode()
                    .put("name", NightNoteService.clip(r.name(), 120))
                    .put("category", NightNoteService.clip(r.category(), 60));
            if (r.wikidata() != null && r.wikidata().matches("Q\\d{1,12}")) {
                input.put("wikidata", r.wikidata());
            }
            notes.request(KIND, r.id(), input, KEEP);
        });
        notes.await(KIND, some.stream().map(SightProfileRequest::id).toList(), WAIT);
    }

    public List<SightProfile> find(List<String> ids) {
        List<NightNoteService.Note> found = notes.find(KIND, ids.stream().filter(i -> i != null && i.length() <= 40).distinct().limit(200).toList());
        Map<String, String> german = translations.find(found.stream().map(n -> text(n.result(), "translate")).filter(Objects::nonNull).distinct().toList());
        return found.stream().map(n -> {
            JsonNode r = n.result();
            if (r == null) {
                return new SightProfile(n.subject(), n.status(), null, List.of(), null, null, false);
            }
            String translation = german.getOrDefault(Objects.requireNonNullElse(text(r, "translate"), ""), "");
            String description = translation.isEmpty() ? text(r, "description") : translation;
            List<String> traits = StreamSupport.stream(r.path("traits").spliterator(), false).map(JsonNode::asString).toList();
            return new SightProfile(n.subject(), n.status(), description, traits, text(r, "duration"),
                    description == null ? null : text(r, "sourceUrl"), !translation.isEmpty());
        }).toList();
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        String id = input.path("wikidata").asString("");
        WikiSummary summary = id.isBlank() ? null : wiki.summary(id).orElse(null);
        Optional<JsonNode> profile = profile(input.path("category").asString(""), summary, json);
        profile.filter(p -> p.has("translate")).ifPresent(p -> translations.request(id, Sentences.first(summary.extract(), MAX_DESCRIPTION)));
        return profile;
    }

    /** Steckbrief aus Rubrik und Wikipedia-Auszug; leer, wenn beide nichts hergeben. */
    static Optional<JsonNode> profile(String category, WikiSummary summary, ObjectMapper json) {
        String text = summary == null ? "" : summary.extract();
        List<String> traits = SightTraits.of(category, text);
        String duration = SightTraits.duration(category, text);
        if (summary == null && traits.isEmpty() && duration == null) {
            return Optional.empty();
        }
        ObjectNode out = json.createObjectNode();
        ArrayNode list = out.putArray("traits");
        traits.forEach(list::add);
        if (duration != null) {
            out.put("duration", duration);
        }
        if (summary != null) {
            out.put("sourceUrl", summary.url());
            if (summary.language().equals("de")) {
                out.put("description", Sentences.first(text, MAX_DESCRIPTION));
            } else {
                out.put("translate", summary.wikidata());
            }
        }
        return Optional.of(out);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.path(field);
        return v != null && v.isString() ? v.asString() : null;
    }
}
