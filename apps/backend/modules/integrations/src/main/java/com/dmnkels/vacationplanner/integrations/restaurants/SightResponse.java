package com.dmnkels.vacationplanner.integrations.restaurants;

import java.time.Instant;
import java.util.List;

/**
 * Antwort von {@code GET /api/v1/sights} (#109): Orte für Aktivitäten im Umkreis, gleicher Ablauf wie bei den
 * Restaurants – {@code status = "loading"} beim ersten Abruf, danach {@code "ready"} aus dem Zwischenspeicher.
 *
 * @param total      Treffer im Umkreis ohne Filter
 * @param categories Kategorien, die es im Umkreis gibt, mit Anzahl – für die Filterauswahl
 */
public record SightResponse(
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
        List<CategoryCount> categories,
        List<SightItem> items,
        RestaurantResponse.Source source,
        Integer retryAfterSeconds,
        String hint) {

    public record CategoryCount(String code, String label, int count) {
    }

    /**
     * Ein Ort. {@code indoor}: {@code true} drinnen, {@code false} draußen, {@code null} gemischt oder unbekannt.
     * {@code free} und {@code wheelchair} wie in OSM erfasst, sonst {@code null}. {@code known}: hat einen
     * Wikidata-Eintrag – ein einfacher, nachvollziehbarer Hinweis auf Bekanntheit.
     */
    public record SightItem(
            String id,
            String name,
            String category,
            String categoryLabel,
            Boolean indoor,
            int distanceM,
            String openingHours,
            Boolean openNow,
            Boolean free,
            String wheelchair,
            boolean known,
            String wikidata,
            String website,
            String mapUrl,
            double latitude,
            double longitude,
            String address,
            Integer languages,
            /** Deutscher, englischer oder umschriebener Name aus OSM bei fremder Schrift; sonst null. */
            String readableName) {
    }

    static SightResponse loading(double lat, double lon, int radiusM) {
        return new SightResponse("loading", false, true, lat, lon, radiusM, null, null, null, 0, List.of(), List.of(),
                RestaurantResponse.Source.OPENSTREETMAP, RestaurantResponse.RETRY_AFTER_SECONDS,
                "Die Orte werden bei OpenStreetMap geladen – beim ersten Mal kann das eine Minute dauern.");
    }
}
