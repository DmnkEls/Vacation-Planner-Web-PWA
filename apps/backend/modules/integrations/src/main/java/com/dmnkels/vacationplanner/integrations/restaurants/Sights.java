package com.dmnkels.vacationplanner.integrations.restaurants;

import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Orte für Aktivitäten im Umkreis (#109): welche OpenStreetMap-Objekte zählen, wie sie heißen und ob sie drinnen
 * oder draußen liegen. Alles fest im Code – kein Ratespiel: Was keiner Kategorie zugeordnet werden kann, fällt weg.
 */
public final class Sights {

    /** Eine Kategorie: deutscher Name und Lage ({@code null} = gemischt oder unbekannt). */
    public record Category(String code, String label, Boolean indoor) {
    }

    private static final Map<String, Category> CATEGORIES = new LinkedHashMap<>();

    static {
        add("museum", "Museum", true);
        add("gallery", "Galerie", true);
        add("aquarium", "Aquarium", true);
        add("theatre", "Theater", true);
        add("attraction", "Sehenswürdigkeit", null);
        add("worship", "Tempel, Kirche, Schrein", null);
        add("historic", "Historischer Ort", false);
        add("viewpoint", "Aussichtspunkt", false);
        add("park", "Park, Garten", false);
        add("nature", "Natur", false);
        add("beach", "Strand", false);
        add("zoo", "Zoo", false);
        add("theme_park", "Freizeitpark", false);
    }

    private static void add(String code, String label, Boolean indoor) {
        CATEGORIES.put(code, new Category(code, label, indoor));
    }

    /**
     * Overpass-Abfrage: nur benannte Objekte; Gotteshäuser nur mit Wikidata-Eintrag (sonst jede Dorfkapelle),
     * {@code out center} liefert auch für Flächen einen Mittelpunkt.
     */
    static final String QUERY = "[out:json][timeout:90];("
            + "nwr[\"tourism\"~\"^(museum|gallery|attraction|viewpoint|zoo|aquarium|theme_park)$\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + "nwr[\"historic\"~\"^(castle|monument|ruins|archaeological_site|city_gate|fort)$\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + "nwr[\"leisure\"~\"^(park|garden|nature_reserve|water_park)$\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + "nwr[\"natural\"=\"beach\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + "nwr[\"amenity\"=\"place_of_worship\"][\"wikidata\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + "nwr[\"amenity\"=\"theatre\"][\"name\"](around:%1$d,%2$.6f,%3$.6f);"
            + ");out center;";

    private Sights() {
    }

    public static List<Category> all() {
        return List.copyOf(CATEGORIES.values());
    }

    public static Category of(String code) {
        return code == null ? null : CATEGORIES.get(code);
    }

    /** Kategorie eines OSM-Objekts nach seinen Tags; {@code null}, wenn es kein Ort für Aktivitäten ist. */
    static String classify(JsonNode tags) {
        String tourism = text(tags, "tourism");
        if (tourism != null) {
            switch (tourism) {
                case "museum", "gallery", "aquarium", "viewpoint", "zoo", "theme_park" -> {
                    return tourism;
                }
                default -> {
                    // „attraction“ unten – ein Gotteshaus oder Park mit tourism=attraction soll seine genauere Art behalten
                }
            }
        }
        String historic = text(tags, "historic");
        String leisure = text(tags, "leisure");
        String amenity = text(tags, "amenity");
        if ("place_of_worship".equals(amenity)) {
            return "worship";
        }
        if ("theatre".equals(amenity)) {
            return "theatre";
        }
        if (historic != null && List.of("castle", "monument", "ruins", "archaeological_site", "city_gate", "fort").contains(historic)) {
            return "historic";
        }
        if ("park".equals(leisure) || "garden".equals(leisure)) {
            return "park";
        }
        if ("nature_reserve".equals(leisure)) {
            return "nature";
        }
        if ("water_park".equals(leisure)) {
            return "theme_park";
        }
        if ("beach".equals(text(tags, "natural"))) {
            return "beach";
        }
        if ("attraction".equals(tourism)) {
            return "attraction";
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isValueNode()) {
            return null;
        }
        String text = value.asString().trim();
        return text.isEmpty() ? null : text;
    }
}
