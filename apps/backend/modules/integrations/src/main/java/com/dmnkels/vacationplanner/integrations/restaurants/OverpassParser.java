package com.dmnkels.vacationplanner.integrations.restaurants;

import tools.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Liest eine Overpass-Antwort ({@code out center}) in die Trefferliste: nur benannte Speisebetriebe mit Koordinaten,
 * nach Entfernung sortiert, höchstens {@link #MAX_RESULTS} – die nächsten zuerst, damit der Zwischenspeicher klein
 * bleibt und die Liste trotzdem vollständig ist, soweit sie jemand ansieht.
 */
@Component
public class OverpassParser {

    /** Obergrenze je Umkreis; in Innenstädten liefert Overpass sonst mehrere Tausend Treffer. */
    static final int MAX_RESULTS = 500;

    private static final Set<String> FOOD = Set.of("restaurant", "fast_food", "cafe");
    /** Läden für den Wocheneinkauf in der Nähe der Unterkunft (#219). */
    private static final Set<String> SHOPS = Set.of("supermarket", "convenience");

    private enum Mode { FOOD, SIGHTS, SHOPS }

    /** Speisebetriebe (#24). */
    public List<Place> parse(JsonNode root, double lat, double lon) {
        return parse(root, lat, lon, Mode.FOOD);
    }

    /** Orte für Aktivitäten (#109), Kategorie nach {@link Sights}. Ein Objekt, das in mehreren Teilabfragen vorkommt, zählt einmal. */
    public List<Place> parseSights(JsonNode root, double lat, double lon) {
        return parse(root, lat, lon, Mode.SIGHTS);
    }

    /** Supermärkte und kleine Läden (#219), Tag {@code shop}. */
    public List<Place> parseShops(JsonNode root, double lat, double lon) {
        return parse(root, lat, lon, Mode.SHOPS);
    }

    private List<Place> parse(JsonNode root, double lat, double lon, Mode mode) {
        List<Place> places = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JsonNode elements = root == null ? null : root.get("elements");
        if (elements != null && elements.isArray()) {
            for (JsonNode element : elements) {
                Place place = toPlace(element, lat, lon, mode);
                if (place != null && !seen.add(place.osmId())) {
                    continue;
                }
                if (place != null) {
                    places.add(place);
                }
            }
        }
        places.sort(Comparator.comparingInt(Place::distanceM));
        return places.size() > MAX_RESULTS ? List.copyOf(places.subList(0, MAX_RESULTS)) : List.copyOf(places);
    }

    private static Place toPlace(JsonNode element, double lat, double lon, Mode mode) {
        boolean sights = mode == Mode.SIGHTS;
        boolean shops = mode == Mode.SHOPS;
        JsonNode tags = element.get("tags");
        if (tags == null || !tags.isObject()) {
            return null;
        }
        String name = text(tags, "name");
        String amenity = text(tags, "amenity");
        String category = sights ? Sights.classify(tags) : null;
        String shop = text(tags, "shop");
        if (shops) {
            if (name == null || looksLikeListing(name) || shop == null || !SHOPS.contains(shop)) {
                return null;
            }
        } else if (name == null || looksLikeListing(name) || (sights ? category == null : amenity == null || !FOOD.contains(amenity))) {
            return null;
        }
        double placeLat;
        double placeLon;
        JsonNode center = element.get("center");
        if (center != null && center.hasNonNull("lat") && center.hasNonNull("lon")) {
            placeLat = center.get("lat").asDouble();
            placeLon = center.get("lon").asDouble();
        } else if (element.hasNonNull("lat") && element.hasNonNull("lon")) {
            placeLat = element.get("lat").asDouble();
            placeLon = element.get("lon").asDouble();
        } else {
            return null;
        }
        String type = text(element, "type");
        JsonNode id = element.get("id");
        if (type == null || id == null) {
            return null;
        }
        return new Place(
                type + "/" + id.asString(),
                name,
                shops ? shop : sights ? (amenity == null ? "" : amenity) : amenity,
                sights ? List.of() : Cuisines.codes(text(tags, "cuisine")),
                text(tags, "opening_hours"),
                placeLat,
                placeLon,
                Geo.distanceMeters(lat, lon, placeLat, placeLon),
                text(tags, "addr:street"),
                text(tags, "addr:housenumber"),
                text(tags, "addr:city"),
                category,
                wikidata(text(tags, "wikidata")),
                website(tags),
                text(tags, "wheelchair"),
                fee(text(tags, "fee")),
                diets(tags),
                null,
                readable(tags, name));
    }

    /**
     * Lesbarer Name für Orte mit fremder Schrift (Wunsch: japanische Namen versteht man nicht): aus OSM, wo Mitwirkende
     * ihn eingetragen haben – Deutsch, Englisch, sonst die Umschrift. Nur wenn er sich vom Namen unterscheidet.
     */
    static String readable(JsonNode tags, String name) {
        for (String key : new String[]{"name:de", "name:en", "int_name", "name:ja-Latn", "name:ja_rm", "name:zh-Latn-pinyin",
                "name:ko-Latn", "name:ru-Latn", "name:el-Latn", "name:ar-Latn", "name:th-Latn"}) {
            String value = text(tags, key);
            if (value != null && !value.equalsIgnoreCase(name) && value.length() <= 120) {
                return value;
            }
        }
        return null;
    }

    private static String wikidata(String value) {
        return value != null && value.matches("Q\\d+") ? value : null;
    }

    /** Nur http(s) – ein {@code javascript:}-Link aus OSM darf nie in der App landen. */
    private static String website(JsonNode tags) {
        String url = text(tags, "website");
        if (url == null) {
            url = text(tags, "contact:website");
        }
        if (url == null) {
            return null;
        }
        String lower = url.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return url;
        }
        return lower.matches("[a-z0-9.-]+\\.[a-z]{2,}(/.*)?") ? "https://" + url : null;
    }

    private static Boolean fee(String value) {
        if ("no".equals(value)) {
            return true;
        }
        return "yes".equals(value) ? false : null;
    }

    private static List<String> diets(JsonNode tags) {
        List<String> diets = new ArrayList<>();
        for (String diet : List.of("vegetarian", "vegan")) {
            String value = text(tags, "diet:" + diet);
            if ("yes".equals(value) || "only".equals(value)) {
                diets.add(diet);
            }
        }
        return diets;
    }

    /**
     * Namen, die wie eine Aufzählung aus Routen- oder Gebietsangaben aussehen („Salida y llegada de, Senderismo, …“),
     * sind keine Ortsnamen und werden verworfen (#189).
     */
    static boolean looksLikeListing(String name) {
        long commas = name.chars().filter(c -> c == ',').count();
        return commas >= 3 || name.length() > 100;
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
