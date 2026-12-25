package com.dmnkels.vacationplanner.integrations.briefing;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.notes.NightNoteService;
import com.dmnkels.vacationplanner.integrations.notes.NoteMaker;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.StreamSupport;

/**
 * Verhaltensregeln je Land (#113): bis zu fünf Sätze im Wortlaut von Wikivoyage. Gibt es mehr passende
 * ({@link RuleSentences}), sucht das Sprachmodell die wichtigsten aus – es nennt nur deren Nummern und schreibt nichts
 * selbst. Steckdose, Notruf und Trinkgeld stehen in {@link CountryFacts}.
 */
@Component
public class CountryRules implements NoteMaker {

    public static final String KIND = "RULES";
    static final Duration KEEP = Duration.ofDays(30);
    static final int MAX_RULES = 5;
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema.";

    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public CountryRules(NightNoteService notes, TextUnderstanding llm, ObjectMapper json) {
        this.notes = notes;
        this.llm = llm;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Regeln aus den passenden Sätzen des Artikels: gleich die ersten, später die Auswahl des Modells. {@code null} ohne Sätze. */
    Briefing.Rules forCountry(String code, List<String> sentences, Briefing.Attribution source) {
        if (sentences.isEmpty()) {
            return null;
        }
        List<String> picked = List.of();
        if (sentences.size() > MAX_RULES && notes.active()) {
            ObjectNode input = json.createObjectNode();
            sentences.forEach(input.putArray("sentences")::add);
            notes.request(KIND, code, input, KEEP);
            picked = notes.find(KIND, List.of(code)).stream().filter(n -> n.result() != null)
                    .flatMap(n -> strings(n.result().path("rules")).stream())
                    .filter(sentences::contains) // der Artikel kann sich seitdem geändert haben
                    .toList();
        }
        List<String> items = picked.isEmpty() ? sentences.stream().limit(MAX_RULES).toList() : picked;
        return new Briefing.Rules("OK", items, source == null ? null : source.url());
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        List<String> sentences = strings(input.path("sentences"));
        if (sentences.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder prompt = new StringBuilder("Hier sind nummerierte Sätze aus einem Reiseführer:\n");
        for (int i = 1; i <= sentences.size(); i++) {
            prompt.append(i).append(": ").append(sentences.get(i - 1)).append('\n');
        }
        prompt.append("\nWähle die fünf Sätze, die für Urlauber am wichtigsten sind: Was muss man beachten, um niemanden zu beleidigen "
                + "oder Ärger zu bekommen? Klare Regeln zu Kleidung, Religion, Gesten, Berührungen, Fotografieren und Verboten gehen vor. "
                + "Jedes Thema nur einmal.");
        ObjectNode schema = json.createObjectNode().put("type", "object");
        schema.putArray("required").add("nummern");
        schema.putObject("properties").putObject("nummern").put("type", "array").put("minItems", 3).put("maxItems", MAX_RULES)
                .putObject("items").put("type", "integer").put("minimum", 1).put("maximum", sentences.size());
        return llm.structuredOrFail(new TextUnderstanding.Task(SYSTEM, prompt.toString(), schema, 60)).flatMap(a -> accept(a, sentences, json));
    }

    /** Die gewählten Sätze im Wortlaut und in der Reihenfolge des Artikels; Nummern, die es nicht gibt, zählen nicht. */
    static Optional<JsonNode> accept(JsonNode answer, List<String> sentences, ObjectMapper json) {
        TreeSet<Integer> numbers = new TreeSet<>();
        for (JsonNode n : answer.path("nummern")) {
            int number = n.asInt(0);
            if (number >= 1 && number <= sentences.size() && numbers.size() < MAX_RULES) {
                numbers.add(number);
            }
        }
        if (numbers.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode out = json.createObjectNode();
        ArrayNode rules = out.putArray("rules");
        numbers.forEach(n -> rules.add(sentences.get(n - 1)));
        return Optional.of(out);
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asString).toList();
    }
}
