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

/**
 * Packvorschläge (#115): Die Grundliste kommt weiter aus Vorlagen und Klima; nachts schlägt das Sprachmodell
 * fehlende Dinge mit kurzem Grund vor. Gegenstand ist ein Hash der Lage (Ziel, Monat, Klima, Aktivitäten) – gleiche
 * Lage, gleiche Vorschläge, und nichts in der Tabelle verweist auf eine Reise.
 */
@Component
public class PackingSuggestions implements NoteMaker {

    public static final String KIND = "PACKING";
    static final Duration KEEP = Duration.ofDays(365);
    static final int MAX_ITEMS = 8;
    static final int MAX_REASON = 120;

    /** Lage der Reise, wie die App sie kennt. {@code climate} z. B. „tagsüber 24 °C, nachts 15 °C, oft Regen“. */
    public record PackingRequest(String destination, String month, Integer nights, String climate, List<String> activities,
                          List<String> existing) {
    }

    public record PackingSuggestion(String item, String reason) {
    }

    /** {@code status}: QUEUED (kommt heute Nacht), OK, EMPTY, OFF (kein Sprachmodell eingerichtet). */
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

    /** Vormerken und liefern, was schon da ist. */
    public PackingResult request(PackingRequest r) {
        if (r == null || r.destination() == null || r.destination().isBlank()) {
            throw new IllegalArgumentException("Reiseziel angeben.");
        }
        ObjectNode input = json.createObjectNode()
                .put("destination", NightNoteService.clip(r.destination(), 120))
                .put("month", NightNoteService.clip(r.month(), 20))
                .put("climate", NightNoteService.clip(r.climate(), 200));
        if (r.nights() != null && r.nights() > 0 && r.nights() < 400) {
            input.put("nights", r.nights());
        }
        ArrayNode activities = input.putArray("activities");
        safe(r.activities()).stream().map(a -> NightNoteService.clip(a, 60)).filter(a -> !a.isBlank()).distinct().sorted().limit(20)
                .forEach(activities::add);
        // Schlüssel ohne die Packliste: Wer einen Vorschlag übernimmt, soll die übrigen nicht verlieren. Die App blendet
        // aus, was inzwischen auf der Liste steht.
        String key = hash(json.writeValueAsString(input));
        ArrayNode existing = input.putArray("existing");
        safe(r.existing()).stream().map(a -> NightNoteService.clip(a, 60)).filter(a -> !a.isBlank()).distinct().sorted().limit(150)
                .forEach(existing::add);
        if (!notes.active()) {
            return new PackingResult(key, "OFF", List.of());
        }
        notes.request(KIND, key, input, KEEP);
        return notes.find(KIND, List.of(key)).stream().findFirst()
                .map(n -> new PackingResult(key, n.status(), n.result() == null ? List.of() : suggestions(n.result())))
                .orElse(new PackingResult(key, "QUEUED", List.of()));
    }

    @Override
    public Optional<JsonNode> make(JsonNode input) {
        List<String> existing = java.util.stream.StreamSupport.stream(input.path("existing").spliterator(), false).map(JsonNode::asString).toList();
        String prompt = "Reiseziel: " + input.path("destination").asString("")
                + "\nMonat: " + input.path("month").asString("")
                + (input.has("nights") ? "\nNächte: " + input.path("nights").asInt() : "")
                + "\nKlima: " + input.path("climate").asString("")
                + "\nGeplante Aktivitäten: " + String.join(", ", java.util.stream.StreamSupport.stream(input.path("activities").spliterator(), false).map(JsonNode::asString).toList())
                + "\nSchon auf der Packliste: " + String.join(", ", existing)
                + "\nWas fehlt noch auf der Packliste? Nenne höchstens acht Dinge, die nicht schon (auch nicht sinngemäß) "
                + "auf der Liste stehen: nur Gegenstände, kein Essen. Dazu jeweils ein Grund auf Deutsch in höchstens zehn Wörtern, der "
                + "sich auf Klima, Monat oder eine geplante Aktivität von oben bezieht. Behaupte nichts, was oben nicht steht.";
        JsonNode schema = json.readTree("""
                {"type":"object","properties":{"vorschlaege":{"type":"array","maxItems":8,"items":{"type":"object",
                  "properties":{"sache":{"type":"string"},"grund":{"type":"string"}},"required":["sache","grund"]}}},
                 "required":["vorschlaege"]}
                """);
        return llm.structured(new TextUnderstanding.Task(SightProfiles.SYSTEM, prompt, schema, 500))
                .flatMap(a -> accept(a, existing, json));
    }

    /** Höchstens acht Vorschläge; verworfen wird, was schon (in ähnlicher Schreibweise) auf der Liste steht. */
    static Optional<JsonNode> accept(JsonNode answer, List<String> existing, ObjectMapper json) {
        List<String> have = existing.stream().map(PackingSuggestions::norm).filter(s -> !s.isEmpty()).toList();
        Map<String, String[]> picked = new LinkedHashMap<>();
        for (JsonNode s : answer.path("vorschlaege")) {
            String item = s.path("sache").asString("").replaceAll("\\s+", " ").trim();
            String reason = s.path("grund").asString("").replaceAll("\\s+", " ").trim();
            String n = norm(item);
            if (item.length() < 2 || item.length() > 40 || n.isEmpty() || picked.containsKey(n) || picked.size() >= MAX_ITEMS) {
                continue;
            }
            if (have.stream().anyMatch(h -> h.contains(n) || n.contains(h))) {
                continue;
            }
            picked.put(n, new String[]{item, shorten(reason)});
        }
        if (picked.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode out = json.createObjectNode();
        ArrayNode list = out.putArray("suggestions");
        picked.values().forEach(v -> list.addObject().put("item", v[0]).put("reason", v[1]));
        return Optional.of(out);
    }

    private static List<PackingSuggestion> suggestions(JsonNode result) {
        return java.util.stream.StreamSupport.stream(result.path("suggestions").spliterator(), false)
                .map(s -> new PackingSuggestion(s.path("item").asString(""), s.path("reason").asString(""))).toList();
    }

    /** Höchstens {@value #MAX_REASON} Zeichen, an einer Wortgrenze gekürzt. */
    static String shorten(String reason) {
        if (reason.length() <= MAX_REASON) {
            return reason;
        }
        int space = reason.lastIndexOf(' ', MAX_REASON - 1);
        return reason.substring(0, space > 0 ? space : MAX_REASON - 1).replaceAll("[\\s,;:–-]+$", "") + "…";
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
