package com.dmnkels.vacationplanner.integrations.names;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Deutsche Übersetzung oder lateinische Umschrift eines Ortsnamens in fremder Schrift (#146-Folge): für Aktivitäten,
 * bei denen OSM keinen lesbaren Namen hat. Das Modell rät; die Antwort wird geprüft, bevor sie die App erreicht.
 */
@Component
public class PlaceNameTranslator {

    static final int MAX_INPUT = 200;
    static final int MAX_OUTPUT = 120;
    /** Mindestens ein lateinischer Buchstabe – eine Antwort in Kanji oder Kana ist keine Übersetzung. */
    private static final Pattern LATIN = Pattern.compile(".*\\p{IsLatin}.*");
    private static final Pattern NON_LATIN = Pattern.compile(".*[^\\x00-\\x7F\\p{IsLatin}\\p{Punct}\\s\\d].*");
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema.";

    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public PlaceNameTranslator(TextUnderstanding llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
    }

    public boolean available() {
        return llm.available();
    }

    /** Leer, wenn das Modell nicht verfügbar ist, der Name schon lateinisch ist oder die Antwort nicht taugt. */
    public Optional<String> translate(String name) {
        String input = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        if (!llm.available() || input.isEmpty() || input.length() > MAX_INPUT || !NON_LATIN.matcher(input).matches()) {
            return Optional.empty();
        }
        JsonNode schema = readSchema();
        String prompt = "Ortsname: " + input + "\n"
                + "Gib den Namen auf Deutsch wieder, wenn es dafür eine übliche Bezeichnung gibt. Sonst gib eine "
                + "lateinische Umschrift an. Eigennamen bleiben, wo sie üblich sind. Keine Erklärungen.";
        return llm.structured(new TextUnderstanding.Task(SYSTEM, prompt, schema, 80))
                .map(answer -> answer.path("name").asString("").replaceAll("\\s+", " ").trim())
                .filter(PlaceNameTranslator::acceptable);
    }

    /** Prüfregeln: nicht leer, kurz genug, und mindestens ein lateinischer Buchstabe in der Antwort. */
    static boolean acceptable(String answer) {
        return !answer.isEmpty() && answer.length() <= MAX_OUTPUT && LATIN.matcher(answer).matches();
    }

    private JsonNode readSchema() {
        return json.readTree("""
                {"type":"object","required":["name"],"properties":{"name":{"type":"string"}}}
                """);
    }
}
