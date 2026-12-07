package com.dmnkels.vacationplanner.integrations.restaurants;

import java.time.Instant;
import java.util.List;

/**
 * Antwort von {@code GET /api/v1/restaurants}: entweder {@code status = "loading"} (die Liste wird im Hintergrund
 * geholt, {@code retryAfterSeconds} sagt, wann erneut zu fragen ist) oder {@code status = "ready"} mit den Treffern.
 * {@code stale = true} heißt: Die Liste stammt aus dem Zwischenspeicher und ist älter als ein Tag, weil der Dienst
 * gerade nicht antwortet – der Rest der Reise bleibt davon unberührt (ADR-0015).
 */
public record RestaurantResponse(
        String status,
        boolean stale,
        boolean refreshing,
        double latitude,
        double longitude,
        int radiusM,
        Instant fetchedAt,
        String zone,
        String localTime,
        int total,
        List<RestaurantItem> items,
        Source source,
        Integer retryAfterSeconds,
        String hint) {

    public static final int RETRY_AFTER_SECONDS = 3;

    /** Ein Speisebetrieb in der Liste; {@code openNow} ist {@code null}, wenn sich die Öffnungszeiten nicht auswerten lassen. */
    public record RestaurantItem(
            String id,
            String name,
            String kind,
            String kindLabel,
            List<String> cuisines,
            String cuisineLabel,
            int distanceM,
            String openingHours,
            Boolean openNow,
            String mapUrl,
            double latitude,
            double longitude,
            String address,
            String website,
            List<String> diets,
            String wheelchair,
            /** Deutscher, englischer oder umschriebener Name aus OSM, wenn der Name eine fremde Schrift hat; sonst null. */
            String readableName) {
    }

    /** Herkunft und Lizenz – muss überall sichtbar sein, wo die Liste erscheint (ODbL). */
    public record Source(String id, String name, String attribution, String license, String url) {
        public static final Source OPENSTREETMAP = new Source("openstreetmap", "OpenStreetMap",
                "© OpenStreetMap-Mitwirkende", "ODbL", "https://www.openstreetmap.org/copyright");
    }

    static RestaurantResponse loading(double lat, double lon, int radiusM) {
        return new RestaurantResponse("loading", false, true, lat, lon, radiusM, null, null, null, 0, List.of(),
                Source.OPENSTREETMAP, RETRY_AFTER_SECONDS,
                "Die Liste wird bei OpenStreetMap geladen – beim ersten Mal kann das eine Minute dauern.");
    }
}
