package com.dmnkels.vacationplanner.integrations.wiki;

import com.dmnkels.vacationplanner.integrations.restaurants.Place;
import com.dmnkels.vacationplanner.integrations.restaurants.SightPopularity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Zählt per Wikidata, in wie vielen Sprachen Wikipedia einen Artikel zu einem Ort hat (#109). Je Abruf der Orte
 * höchstens {@value #MAX_IDS} Kennungen in Paketen zu 50 – das passiert im Hintergrund zusammen mit Overpass.
 */
@Component
public class WikidataSightPopularity implements SightPopularity {

    private static final Logger log = LoggerFactory.getLogger(WikidataSightPopularity.class);
    static final int MAX_IDS = 300;
    private static final int BATCH = 50;

    private final WikiClient client;
    private final ObjectMapper json;

    public WikidataSightPopularity(WikiClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    @Override
    public List<Place> enrich(List<Place> places) {
        List<String> ids = places.stream().map(Place::wikidata).filter(id -> id != null).distinct().limit(MAX_IDS).toList();
        Map<String, Integer> counts = new HashMap<>();
        try {
            for (int i = 0; i < ids.size(); i += BATCH) {
                JsonNode entities = json.readTree(client.entities(ids.subList(i, Math.min(ids.size(), i + BATCH)))).path("entities");
                for (Map.Entry<String, JsonNode> entity : entities.properties()) {
                    counts.put(entity.getKey(), languages(entity.getValue().path("sitelinks")));
                }
            }
        } catch (RuntimeException e) {
            log.warn("[sights] Wikidata nicht erreichbar, Bekanntheit fehlt: {}", e.getMessage());
        }
        if (counts.isEmpty()) {
            return places;
        }
        List<Place> result = new ArrayList<>(places.size());
        for (Place place : places) {
            Integer count = place.wikidata() == null ? null : counts.get(place.wikidata());
            result.add(count == null ? place : place.withLanguages(count));
        }
        return result;
    }

    /** Nur echte Sprach-Wikipedias: „dewiki“, nicht „commonswiki“ oder „dewikivoyage“. */
    static int languages(JsonNode sitelinks) {
        int n = 0;
        for (Map.Entry<String, JsonNode> link : sitelinks.properties()) {
            String site = link.getKey();
            if (site.endsWith("wiki") && !site.equals("commonswiki") && !site.equals("specieswiki") && !site.equals("metawiki")) {
                n++;
            }
        }
        return n;
    }
}
