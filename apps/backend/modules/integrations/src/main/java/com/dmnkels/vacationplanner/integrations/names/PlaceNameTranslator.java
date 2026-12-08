package com.dmnkels.vacationplanner.integrations.names;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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

    /** Wie lange eine Anfrage höchstens wartet; das Modell rechnet danach im Hintergrund weiter. */
    static final Duration WAIT = Duration.ofSeconds(10);
    private static final int MAX_CACHE = 500;

    /** Fertige und laufende Übersetzungen je Name: Die erste Anfrage stößt an, spätere bekommen das Ergebnis sofort. */
    private final Map<String, CompletableFuture<Optional<String>>> jobs = new ConcurrentHashMap<>();
    private Duration wait = WAIT;

    void waitFor(Duration wait) {
        this.wait = wait;
    }

    /**
     * Leer, wenn das Modell nicht verfügbar ist, der Name schon lateinisch ist, die Antwort nicht taugt – oder wenn es
     * länger als {@link #WAIT} dauert. Dann rechnet das Modell im Hintergrund weiter, und dieselbe Anfrage danach
     * liefert das Ergebnis (kein Warten auf einer Seite, auf dem NAS dauert eine Antwort Minuten).
     */
    public Optional<String> translate(String name) {
        String input = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        if (!llm.available() || input.isEmpty() || input.length() > MAX_INPUT || !NON_LATIN.matcher(input).matches()) {
            return Optional.empty();
        }
        if (jobs.size() >= MAX_CACHE) {
            jobs.values().removeIf(CompletableFuture::isDone);
        }
        CompletableFuture<Optional<String>> job = jobs.computeIfAbsent(input,
                key -> CompletableFuture.supplyAsync(() -> ask(key), Thread::startVirtualThread));
        job.thenAccept(result -> {
            if (result.isEmpty()) {
                jobs.remove(input, job); // nichts gelernt: beim nächsten Mal noch einmal versuchen
            }
        });
        try {
            return job.get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException e) {
            jobs.remove(input, job);
            return Optional.empty();
        }
    }

    private Optional<String> ask(String input) {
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
