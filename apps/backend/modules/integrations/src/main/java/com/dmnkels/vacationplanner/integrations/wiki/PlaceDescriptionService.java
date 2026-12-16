package com.dmnkels.vacationplanner.integrations.wiki;

import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Optional;

/**
 * Kurzbeschreibung für einen Ort ohne Wikipedia-Artikel über Wikidata (#213, Teil 2). Reihenfolge:
 * Wikipedia über Wikidata, dann der Einleitungstext von Wikivoyage (freie Lizenz, CC BY-SA), zuletzt ein
 * Satz aus Kategorie und Ort. Kein kostenpflichtiger Dienst, kein LLM, keine Scraper-Quellen.
 */
@Service
public class PlaceDescriptionService {

    static final int MAX_INTRO = 400;
    static final String WIKIVOYAGE_LICENSE = "CC BY-SA 4.0";
    private static final String[] LANGUAGES = {"de", "en"};

    /** Eine Beschreibung: Text, Herkunft (wikipedia | wikivoyage | tags), Sprache, Link und Lizenz (leer bei tags). */
    public record Description(String text, String source, String language, String url, String license) {
    }

    private final WikiService wiki;
    private final WikiClient client;
    private final ObjectMapper json;

    public PlaceDescriptionService(WikiService wiki, WikiClient client, ObjectMapper json) {
        this.wiki = wiki;
        this.client = client;
        this.json = json;
    }

    /**
     * @param wikidataId Wikidata-Kennung, falls der Ort eine hat (sonst leer)
     * @param categoryLabel Kategorie wie „Museum“ oder „Park“
     * @param city Ort, falls bekannt
     */
    public Description describe(String name, String wikidataId, String categoryLabel, String city) {
        if (wikidataId != null && !wikidataId.isBlank()) {
            try {
                Optional<WikiSummary> summary = wiki.summary(wikidataId);
                if (summary.isPresent()) {
                    WikiSummary s = summary.get();
                    return new Description(s.extract(), "wikipedia", s.language(), s.url(), s.license());
                }
            } catch (IllegalArgumentException | WikiUnavailableException e) {
                // ungültige Kennung oder Wikipedia gerade nicht erreichbar: weiter mit Wikivoyage
            }
        }
        for (String language : LANGUAGES) {
            try {
                Optional<Intro> intro = introOf(json.readTree(client.wikivoyageText(language, name)), name);
                if (intro.isPresent()) {
                    Intro i = intro.get();
                    String url = "https://" + language + ".wikivoyage.org/wiki/" + i.title().replace(' ', '_');
                    return new Description(i.text(), "wikivoyage", language, url, WIKIVOYAGE_LICENSE);
                }
            } catch (RuntimeException e) {
                // Wikivoyage antwortet nicht oder hat keinen Artikel: nächste Sprache bzw. Satz aus den Tags
            }
        }
        return new Description(tagSentence(name, categoryLabel, city), "tags", "de", null, null);
    }

    /** Einleitung eines Wikivoyage-Artikels (Antwort von {@code action=query, prop=extracts}); leer ohne Text. */
    static Optional<Intro> introOf(JsonNode root, String fallbackTitle) {
        JsonNode pages = root.path("query").path("pages");
        for (Map.Entry<String, JsonNode> page : pages.properties()) {
            JsonNode node = page.getValue();
            if (node.has("missing")) {
                continue;
            }
            String extract = node.path("extract").asString("");
            int firstSection = extract.indexOf("\n== ");
            String head = firstSection > 0 ? extract.substring(0, firstSection) : extract;
            String text = WikiService.shorten(head.replace("\n", " "));
            if (text.isBlank() || text.length() < 40) {
                continue;
            }
            if (text.length() > MAX_INTRO) {
                text = text.substring(0, MAX_INTRO);
            }
            return Optional.of(new Intro(text, node.path("title").asString(fallbackTitle)));
        }
        return Optional.empty();
    }

    /** Ein Satz aus Kategorie und Ort, wenn es keinen Text gibt. */
    static String tagSentence(String name, String categoryLabel, String city) {
        String category = categoryLabel == null || categoryLabel.isBlank() ? "Ort" : categoryLabel;
        String where = city == null || city.isBlank() ? "" : " in " + city;
        return name + " ist ein Ort der Kategorie " + category.toLowerCase(java.util.Locale.GERMAN) + where + ". Mehr ist nicht bekannt.";
    }

    record Intro(String text, String title) {
    }
}
