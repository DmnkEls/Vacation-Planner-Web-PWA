package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.StreamSupport;

/**
 * Packvorschläge (#115) aus dem festen {@link PackingCatalog}: Was zu Klima, Dauer und Land passt, ist sofort da, auch
 * ohne Sprachmodell. Das Modell ordnet nur jede geplante Aktivität einer Art zu („Strand“, „Tempel“ …); was man dafür
 * braucht, steht wieder im Katalog. Gegenstand des Auftrags ist ein Hash aus Ziel und Aktivitäten – nichts in der
 * Tabelle verweist auf eine Reise.
 */
@Component
public class PackingSuggestions implements NoteMaker {

    public static final String KIND = "PACKING";
    static final Duration KEEP = Duration.ofDays(365);
    static final int MAX_ITEMS = 8;

    /** Lage der Reise, wie die App sie kennt. {@code climate} z. B. „tagsüber 24 °C, nachts 15 °C, oft Regen“. */
    public record PackingRequest(String destination, String month, Integer nights, String climate, List<String> activities,
                          List<String> existing) {
    }

    public record PackingSuggestion(String item, String reason) {
    }

    /** {@code status}: QUEUED (Vorschläge zu den Aktivitäten kommen noch dazu), OK, EMPTY (nichts zu ergänzen). */
    public record PackingResult(String key, String status, List<PackingSuggestion> suggestions) {
    }

    private final NightNoteService notes;
    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public PackingSuggestions(NightNoteService notes, TextUnderstanding llm, ObjectMapper json) {
        this.notes = notes;
        this.llm = llm;
        this.json = json;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Vorschläge zur Lage der Reise; solange die Aktivitäten noch nicht zugeordnet sind, mit Status QUEUED. */
    public PackingResult request(PackingRequest r) {
        if (r == null || r.destination() == null || r.destination().isBlank()) {
            throw new IllegalArgumentException("Reiseziel angeben.");
        }
        String destination = NightNoteService.clip(r.destination(), 120);
        List<String> titles = safe(r.activities()).stream().map(a -> PackingCatalog.shorten(NightNoteService.clip(a, 200))).filter(a -> !a.isBlank()).distinct().sorted().limit(20).toList();
        ObjectNode input = json.createObjectNode().put("destination", destination);
        titles.forEach(input.putArray("activities")::add);
        String key = hash(json.writeValueAsString(input));

        Map<String, String> kinds = Map.of();
        boolean waiting = false;
        if (!titles.isEmpty() && notes.active()) {
            notes.request(KIND, key, input, KEEP);
            NightNoteService.Note note = notes.find(KIND, List.of(key)).stream().findFirst().orElse(null);
            waiting = note == null || note.status().equals("QUEUED");
            kinds = note == null || note.result() == null ? Map.of() : kinds(titles, note.result().path("kinds"));
        }
        Integer nights = r.nights() != null && r.nights() > 0 && r.nights() < 400 ? r.nights() : null;
        List<PackingSuggestion> list = PackingCatalog.suggest(PackingCatalog.trip(destination, nights, NightNoteService.clip(r.climate(), 200)),
                kinds, safe(r.existing()), MAX_ITEMS);
        return new PackingResult(key, waiting ? "QUEUED" : list.isEmpty() ? "EMPTY" : "OK", list);
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        List<String> titles = StreamSupport.stream(input.path("activities").spliterator(), false).map(JsonNode::asString).toList();
        StringBuilder prompt = new StringBuilder("Reiseziel: ").append(input.path("destination").asString("")).append("\nGeplante Aktivitäten:\n");
        ObjectNode schema = json.createObjectNode().put("type", "object");
        ArrayNode required = schema.putArray("required");
        ObjectNode properties = schema.putObject("properties");
        for (int i = 1; i <= titles.size(); i++) {
            prompt.append(i).append(": ").append(titles.get(i - 1)).append('\n');
            required.add(String.valueOf(i));
            PackingCatalog.KINDS.keySet().forEach(properties.putObject(String.valueOf(i)).put("type", "string").putArray("enum")::add);
        }
        prompt.append("\nOrdne jede Aktivität genau einer Art zu:\n");
        PackingCatalog.KINDS.forEach((kind, examples) -> prompt.append("- ").append(kind).append(": ").append(examples).append('\n'));
        prompt.append("Wenn der Titel nicht erkennen lässt, was es ist, nimm „").append(PackingCatalog.OTHER).append("“.");
        return llm.structuredOrFail(new TextUnderstanding.Task(TextTranslations.SYSTEM, prompt.toString(), schema, 30 + 12 * titles.size()))
                .map(answer -> accept(answer, titles.size(), json));
    }

    /** Je Aktivität eine bekannte Art in der Reihenfolge der Titel; alles andere zählt als unklar. */
    static JsonNode accept(JsonNode answer, int count, ObjectMapper json) {
        ObjectNode out = json.createObjectNode();
        ArrayNode kinds = out.putArray("kinds");
        for (int i = 1; i <= count; i++) {
            String kind = answer.path(String.valueOf(i)).asString("");
            kinds.add(PackingCatalog.KINDS.containsKey(kind) ? kind : PackingCatalog.OTHER);
        }
        return out;
    }

    private static Map<String, String> kinds(List<String> titles, JsonNode kinds) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < titles.size(); i++) {
            out.put(titles.get(i), kinds.path(i).asString(PackingCatalog.OTHER));
        }
        return out;
    }

    static String norm(String s) {
        return s.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list.stream().filter(java.util.Objects::nonNull).toList();
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)))
                    .substring(0, 40);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
