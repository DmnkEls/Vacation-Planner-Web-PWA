package com.dmnkels.vacationplanner.integrations.menus;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Speisekarten Stufe 2 (#111): Das Sprachmodell ordnet die per Regel gefundenen Preiszeilen einer Rubrik zu und gibt
 * jedem Gericht einen kurzen deutschen Namen. Es sieht nur Zeilennummern und Text – Preis und Währung stehen schon
 * fest (Stufe 1) und werden nie aus der Antwort übernommen. Unbekannte Rubriken, doppelte oder erfundene Zeilen
 * verwirft der Code.
 */
@Component
public class MenuClassifier {

    /** Ein Gericht der Karte, wie die App es zeigt. */
    public record MenuItem(String original, String german, String section, BigDecimal price, String currency) {
    }

    static final Set<String> SECTIONS = Set.of("Vorspeise", "Hauptgericht", "Beilage", "Dessert", "Getraenk");
    static final int MAX_LINES = 40;
    static final int MAX_LINE = 100;
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Alle Texte, die du selbst formulierst, schreibst du auf Deutsch.";

    private final TextUnderstanding llm;
    private final ObjectMapper json;

    public MenuClassifier(TextUnderstanding llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
    }

    public boolean available() {
        return llm.available();
    }

    /**
     * Leer, wenn das Modell nicht verfügbar ist oder nichts Brauchbares liefert. Zeilen ohne Namen bekommt es nicht: Zu
     * einem bloßen „6,95 €“ erfindet es sonst ein Gericht.
     */
    public Optional<List<MenuItem>> classify(List<MenuPrices.PriceLine> all) {
        List<MenuPrices.PriceLine> lines = all.stream().filter(l -> MenuPrices.named(l.line())).toList();
        if (!llm.available() || lines.isEmpty()) {
            return Optional.empty();
        }
        List<MenuPrices.PriceLine> shown = lines.size() > MAX_LINES ? lines.subList(0, MAX_LINES) : lines;
        StringBuilder prompt = new StringBuilder("""
                Hier sind nummerierte Zeilen einer Speisekarte. Ordne jede Zeile genau einer Rubrik zu \
                (Vorspeise, Hauptgericht, Beilage, Dessert, Getraenk) und gib dem Gericht einen kurzen deutschen Namen \
                (übersetzen, wenn es nicht schon deutsch ist; Eigennamen dürfen bleiben). Nur was in der Zeile steht, nichts \
                dazuerfinden. Preise nicht wiedergeben.
                """);
        for (int i = 0; i < shown.size(); i++) {
            prompt.append(i + 1).append(": ").append(MenuPrices.clip(shown.get(i).line(), MAX_LINE)).append('\n');
        }
        JsonNode schema = json.readTree("""
                {"type":"object","required":["eintraege"],"properties":{"eintraege":{"type":"array","items":{
                  "type":"object","required":["zeile","rubrik","deutsch"],"properties":{
                    "zeile":{"type":"integer"},
                    "rubrik":{"type":"string","enum":["Vorspeise","Hauptgericht","Beilage","Dessert","Getraenk"]},
                    "deutsch":{"type":"string"}}}}}}
                """);
        return llm.structured(new TextUnderstanding.Task(SYSTEM, prompt.toString(), schema, 40 * shown.size() + 100))
                .map(answer -> accept(answer, shown))
                .filter(items -> !items.isEmpty());
    }

    /** Prüfregeln: nur bekannte Zeilen und Rubriken, jede Zeile einmal, Name kurz und nicht leer. */
    static List<MenuItem> accept(JsonNode answer, List<MenuPrices.PriceLine> lines) {
        Map<Integer, MenuItem> byLine = new LinkedHashMap<>();
        for (JsonNode entry : answer.path("eintraege")) {
            int line = entry.path("zeile").asInt(-1);
            String section = entry.path("rubrik").asString("");
            String german = entry.path("deutsch").asString("").replaceAll("\\s+", " ").trim();
            if (line < 1 || line > lines.size() || !SECTIONS.contains(section) || german.isEmpty() || byLine.containsKey(line)) {
                continue;
            }
            if (german.length() > 80) {
                german = german.substring(0, 80).trim() + "…";
            }
            MenuPrices.PriceLine source = lines.get(line - 1);
            byLine.put(line, new MenuItem(source.line(), german, section, source.amount(), source.currency()));
        }
        return new ArrayList<>(byLine.values());
    }
}
