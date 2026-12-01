package com.dmnkels.vacationplanner.integrations.restaurants;

import tools.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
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

    public List<Place> parse(JsonNode root, double lat, double lon) {
        List<Place> places = new ArrayList<>();
        JsonNode elements = root == null ? null : root.get("elements");
        if (elements != null && elements.isArray()) {
            for (JsonNode element : elements) {
                Place place = toPlace(element, lat, lon);
                if (place != null) {
                    places.add(place);
                }
            }
        }
        places.sort(Comparator.comparingInt(Place::distanceM));
        return places.size() > MAX_RESULTS ? List.copyOf(places.subList(0, MAX_RESULTS)) : List.copyOf(places);
    }

    private static Place toPlace(JsonNode element, double lat, double lon) {
        JsonNode tags = element.get("tags");
        if (tags == null || !tags.isObject()) {
            return null;
        }
        String name = text(tags, "name");
        String amenity = text(tags, "amenity");
        if (name == null || amenity == null || !FOOD.contains(amenity)) {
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
                amenity,
                Cuisines.codes(text(tags, "cuisine")),
                text(tags, "opening_hours"),
                placeLat,
                placeLon,
                Geo.distanceMeters(lat, lon, placeLat, placeLon),
                text(tags, "addr:street"),
                text(tags, "addr:housenumber"),
                text(tags, "addr:city"));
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
