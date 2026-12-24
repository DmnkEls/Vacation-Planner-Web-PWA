package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.wiki.WikiService;
import com.dmnkels.vacationplanner.integrations.wiki.WikiSummary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Steckbriefe für Orte (#112): weiche Merkmale aus einer festen Liste, ungefähre Dauer und – nur wenn es einen
 * Wikipedia-Auszug gibt – eine kurze deutsche Beschreibung daraus. Ohne Quelle keine Beschreibung: Das Modell soll
 * nichts über einen Ort behaupten, das nirgends steht.
 */
@Component
public class SightProfiles implements NoteMaker {

    public static final String KIND = "SIGHT";
    static final Duration KEEP = Duration.ofDays(180);
    static final int MAX_PER_REQUEST = 40;
    public static final List<String> TRAITS = List.of("romantisch", "regentag", "ruhig", "lokal", "familie", "aussicht");
    public static final List<String> DURATIONS = List.of("unter 1 h", "1–3 h", "halber Tag");

    /** Vormerken aus der Liste der Orte. */
    public record SightProfileRequest(String id, String name, String category, String wikidata) {
    }

    /** Für die App. {@code status}: QUEUED, OK, EMPTY. */
    public record SightProfile(String id, String status, String description, List<String> traits, String duration,
                          String sourceUrl) {
    }

    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final WikiService wiki;
    private final ObjectMapper json;

    public SightProfiles(NightNoteService notes, TextUnderstanding llm,
                         WikiService wiki, ObjectMapper json) {
        this.notes = notes;
        this.llm = llm;
        this.wiki = wiki;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    public void request(List<SightProfileRequest> requests) {
        requests.stream().limit(MAX_PER_REQUEST).forEach(r -> {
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
    }

    public List<SightProfile> find(List<String> ids) {
        return notes.find(KIND, ids.stream().filter(i -> i != null && i.length() <= 40).distinct().limit(200).toList()).stream()
                .map(n -> {
                    JsonNode r = n.result();
                    if (r == null) {
                        return new SightProfile(n.subject(), n.status(), null, List.of(), null, null);
                    }
                    List<String> traits = java.util.stream.StreamSupport.stream(r.path("traits").spliterator(), false).map(JsonNode::asString).toList();
                    return new SightProfile(n.subject(), n.status(), text(r, "description"), traits, text(r, "duration"),
                            text(r, "sourceUrl"));
                })
                .toList();
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        String name = input.path("name").asString("");
        String category = input.path("category").asString("");
        WikiSummary summary = summary(input.path("wikidata").asString(""));
        StringBuilder prompt = new StringBuilder("Ort: ").append(name).append("\nRubrik in der App (Sammelbegriff, trifft nicht wörtlich zu): ").append(category).append('\n');
        if (summary != null) {
            prompt.append("Auszug aus Wikipedia (").append(summary.language()).append("):\n").append(summary.extract()).append('\n');
        }
        prompt.append("""
                Wähle passende Merkmale nur aus dieser Liste: romantisch, regentag (gut bei Regen), ruhig, lokal \
                (eher von Einheimischen besucht als von Touristen), familie (gut mit Kindern), aussicht. \
                Schätze die übliche Besuchsdauer. """);
        prompt.append(summary == null
                ? "Lass die Beschreibung leer."
                : "Schreibe eine Beschreibung in ein bis zwei Sätzen auf Deutsch, nur mit Angaben aus dem Auszug. "
                        + "Nenne den Ort so, wie ihn der Auszug nennt, und übernimm Angaben genau: „die älteste“ ist nicht „eine der ältesten“.");
        JsonNode schema = json.readTree("""
                {"type":"object","properties":{
                  "beschreibung":{"type":"string"},
                  "merkmale":{"type":"array","items":{"type":"string","enum":["romantisch","regentag","ruhig","lokal","familie","aussicht"]}},
                  "dauer":{"type":"string","enum":["unter 1 h","1–3 h","halber Tag"]}},
                 "required":["beschreibung","merkmale","dauer"]}
                """);
        boolean withSource = summary != null;
        String sourceUrl = withSource ? summary.url() : null;
        return llm.structured(new TextUnderstanding.Task(SYSTEM, prompt.toString(), schema, 300))
                .flatMap(answer -> accept(answer, withSource, sourceUrl, json));
    }

    private WikiSummary summary(String wikidata) {
        if (wikidata.isBlank()) {
            return null;
        }
        try {
            return wiki.summary(wikidata).orElse(null);
        } catch (RuntimeException e) {
            return null; // ohne Auszug weiter – dann eben ohne Beschreibung
        }
    }

    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Alle Texte, die du selbst formulierst, schreibst du auf Deutsch.";

    static Optional<JsonNode> accept(JsonNode answer, boolean withSource, String sourceUrl, ObjectMapper json) {
        Set<String> traits = new LinkedHashSet<>();
        for (JsonNode t : answer.path("merkmale")) {
            String v = t.asString("");
            if (TRAITS.contains(v) && traits.size() < 4) {
                traits.add(v);
            }
        }
        String duration = answer.path("dauer").asString("");
        String description = withSource ? answer.path("beschreibung").asString("").trim() : "";
        if (description.length() > 320) {
            int end = description.lastIndexOf(". ", 320);
            description = end > 80 ? description.substring(0, end + 1) : "";
        }
        if (description.length() < 20) {
            description = "";
        }
        if (traits.isEmpty() && !DURATIONS.contains(duration) && description.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode out = json.createObjectNode();
        ArrayNode list = out.putArray("traits");
        traits.forEach(list::add);
        if (DURATIONS.contains(duration)) {
            out.put("duration", duration);
        }
        if (!description.isEmpty()) {
            out.put("description", description);
            out.put("sourceUrl", sourceUrl);
        }
        return Optional.of(out);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isString() ? v.asString() : null;
    }
}
