package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Englische Wikipedia-Sätze ins Deutsche übersetzen, wenn es keinen deutschen Artikel gibt (#112). Übernommen wird nur,
 * was dieselben Zahlen enthält, ähnlich lang und wirklich deutsch ist; die App kennzeichnet den Text als übersetzt.
 */
@Component
public class TextTranslations implements NoteMaker {

    public static final String KIND = "TEXT";
    static final Duration KEEP = Duration.ofDays(365);
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Alle Texte, die du selbst formulierst, schreibst du auf Deutsch.";
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern ENGLISH = Pattern.compile("(?i)\\b(?:the|and|was|with|which|located|is an?)\\b");

    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public TextTranslations(NightNoteService notes, TextUnderstanding llm, ObjectMapper json) {
        this.notes = notes;
        this.llm = llm;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Übersetzung vormerken; {@code subject} ist die Wikidata-Kennung des Orts. */
    public void request(String subject, String english) {
        if (notes.active()) {
            notes.request(KIND, subject, json.createObjectNode().put("text", english), KEEP);
        }
    }

    /** Fertige Übersetzungen je Kennung. */
    public Map<String, String> find(Collection<String> subjects) {
        return notes.find(KIND, subjects).stream()
                .filter(n -> n.result() != null)
                .collect(Collectors.toMap(NightNoteService.Note::subject, n -> n.result().path("text").asString("")));
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        String english = input.path("text").asString("");
        String prompt = "Übersetze diesen Text ins Deutsche. Satz für Satz, vollständig und genau, ohne etwas hinzuzufügen. "
                + "Eigennamen, Jahreszahlen und Maße bleiben, wie sie sind.\n\n" + english;
        JsonNode schema = json.readTree("""
                {"type":"object","required":["deutsch"],"properties":{"deutsch":{"type":"string"}}}
                """);
        return llm.structuredOrFail(new TextUnderstanding.Task(SYSTEM, prompt, schema, 300))
                .map(a -> a.path("deutsch").asString("").replaceAll("\\s+", " ").trim())
                .filter(german -> faithful(english, german))
                .map(german -> json.createObjectNode().put("text", german));
    }

    /** Dieselben Zahlen, ähnliche Länge, nicht mehr englisch. */
    static boolean faithful(String english, String german) {
        double ratio = (double) german.length() / Math.max(1, english.length());
        return ratio >= 0.6 && ratio <= 1.7 && numbers(english).equals(numbers(german))
                && ENGLISH.matcher(german).results().count() < 2;
    }

    private static List<String> numbers(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text.replaceAll("(?<=\\d)[.,](?=\\d{3})", ""));
        while (m.find()) {
            out.add(m.group());
        }
        out.sort(null);
        return out;
    }
}
