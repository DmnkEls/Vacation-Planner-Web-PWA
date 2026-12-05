package com.dmnkels.vacationplanner.integrations.briefing;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.notes.NightNoteService;
import com.dmnkels.vacationplanner.integrations.notes.NoteMaker;
import com.dmnkels.vacationplanner.integrations.wiki.WikiClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Verhaltensregeln je Land (#113): Nachts fasst das Sprachmodell die Wikivoyage-Abschnitte (Respekt, Sicherheit,
 * Geld …) zu höchstens fünf kurzen Regeln auf Deutsch zusammen. Steckdose, Spannung, Notruf, Trinkgeld bleiben in
 * {@link CountryFacts} – feste Daten kommen nie aus dem Modell.
 */
@Component
public class CountryRules implements NoteMaker {

    public static final String KIND = "RULES";
    static final Duration KEEP = Duration.ofDays(30);
    static final int MAX_INPUT = 5000;
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Alle Texte, die du selbst formulierst, schreibst du auf Deutsch.";

    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final WikiClient wiki;
    private final ObjectMapper json;

    public CountryRules(NightNoteService notes, TextUnderstanding llm, WikiClient wiki, ObjectMapper json) {
        this.notes = notes;
        this.llm = llm;
        this.wiki = wiki;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Bekannte Regeln liefern und, falls nötig, für die Nacht vormerken. {@code null} ohne Sprachmodell. */
    Briefing.Rules forCountry(String code, String wikidata, Briefing.Attribution source) {
        if (!notes.active()) {
            return null;
        }
        notes.request(KIND, code, json.createObjectNode().put("code", code).put("wikidata", wikidata), KEEP);
        return notes.find(KIND, List.of(code)).stream().findFirst()
                .map(n -> new Briefing.Rules(n.status(),
                        n.result() == null ? List.of() : java.util.stream.StreamSupport.stream(n.result().path("rules").spliterator(), false).map(JsonNode::asString).toList(),
                        source == null ? null : source.url()))
                .orElse(new Briefing.Rules("QUEUED", List.of(), null));
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        String wikidata = input.path("wikidata").asString("");
        if (!wikidata.matches("Q\\d{1,12}")) {
            return Optional.empty();
        }
        BriefingService.Found found = BriefingService.wikivoyage(wiki, json, wikidata);
        if (found == null) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder();
        for (Briefing.Section s : found.sections()) {
            if (text.length() > MAX_INPUT) {
                break;
            }
            text.append("## ").append(s.title()).append('\n').append(s.text()).append("\n\n");
        }
        String prompt = "Hier sind Abschnitte eines Reiseführers über das Land "
                + Locale.of("", input.path("code").asString("")).getDisplayCountry(Locale.GERMAN) + ":\n\n"
                + (text.length() > MAX_INPUT ? text.substring(0, MAX_INPUT) : text)
                + "\nFasse die wichtigsten Verhaltensregeln für Reisende in höchstens fünf kurzen Sätzen auf Deutsch zusammen "
                + "(Umgangsformen, Kleidung, Tabus, Sicherheit). Nur was im Text steht, keine Zahlen, Telefonnummern oder Preise.";
        JsonNode schema = json.readTree("""
                {"type":"object","properties":{"regeln":{"type":"array","items":{"type":"string"},"maxItems":5}},
                 "required":["regeln"]}
                """);
        return llm.structured(new TextUnderstanding.Task(SYSTEM, prompt, schema, 400)).flatMap(a -> accept(a, json));
    }

    /** Höchstens fünf Regeln, je 10–200 Zeichen, ohne Dopplungen und ohne Ziffern (keine Fakten aus dem Modell). */
    static Optional<JsonNode> accept(JsonNode answer, ObjectMapper json) {
        Set<String> rules = new LinkedHashSet<>();
        for (JsonNode r : answer.path("regeln")) {
            String v = r.asString("").replaceAll("\\s+", " ").trim();
            if (v.length() >= 10 && v.length() <= 200 && !v.matches(".*\\d.*") && rules.size() < 5) {
                rules.add(v);
            }
        }
        if (rules.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode out = json.createObjectNode();
        ArrayNode list = out.putArray("rules");
        rules.forEach(list::add);
        return Optional.of(out);
    }
}
