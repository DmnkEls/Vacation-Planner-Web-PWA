package com.dmnkels.vacationplanner.integrations.wiki;

import com.dmnkels.vacationplanner.integrations.Sentences;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Wikipedia-Auszug zu einem Ort (#117, Stufe 1 ohne LLM): Wikidata nennt die Artikel, bevorzugt wird der deutsche,
 * sonst der englische; davon die ersten Sätze. Ergebnisse (auch „kein Artikel“) bleiben 30 Tage im Speicher,
 * höchstens {@value #MAX_ENTRIES} Orte – die App fragt nur auf Tipp und nur für Orte mit Wikidata-Eintrag.
 */
@Service
public class WikiService {

    static final int MAX_EXTRACT = 600;
    static final int MAX_ENTRIES = 2000;
    static final Duration KEEP = Duration.ofDays(30);
    static final List<String> LANGUAGES = List.of("de", "en");

    private record Cached(Optional<WikiSummary> summary, Instant at) {
    }

    private final WikiClient client;
    private final ObjectMapper json;
    private final Clock clock;
    private final Map<String, Cached> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cached> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    public WikiService(WikiClient client, ObjectMapper json, Clock clock) {
        this.client = client;
        this.json = json;
        this.clock = clock;
    }

    /**
     * @throws IllegalArgumentException   bei einer Kennung, die nicht wie {@code Q123} aussieht
     * @throws WikiUnavailableException   wenn Wikidata oder Wikipedia nicht antworten
     * @return leer, wenn es weder einen deutschen noch einen englischen Artikel gibt
     */
    public Optional<WikiSummary> summary(String wikidataId) {
        String id = wikidataId == null ? "" : wikidataId.trim();
        if (!id.matches("Q\\d{1,12}")) {
            throw new IllegalArgumentException("Wikidata-Kennung wie Q12345 angeben.");
        }
        Instant now = clock.instant();
        synchronized (cache) {
            Cached hit = cache.get(id);
            if (hit != null && hit.at().plus(KEEP).isAfter(now)) {
                return hit.summary();
            }
        }
        Optional<WikiSummary> fresh = load(id);
        synchronized (cache) {
            cache.put(id, new Cached(fresh, now));
        }
        return fresh;
    }

    private Optional<WikiSummary> load(String id) {
        try {
            JsonNode sitelinks = json.readTree(client.entity(id)).path("entities").path(id).path("sitelinks");
            int languages = 0;
            for (Map.Entry<String, JsonNode> link : sitelinks.properties()) {
                String site = link.getKey();
                // nur echte Sprach-Wikipedias: „dewiki“, nicht „commonswiki“, „dewikivoyage“ …
                if (site.endsWith("wiki") && !site.equals("commonswiki") && !site.equals("specieswiki") && !site.equals("metawiki")) {
                    languages++;
                }
            }
            for (String language : LANGUAGES) {
                String title = sitelinks.path(language + "wiki").path("title").asString("");
                if (title.isBlank()) {
                    continue;
                }
                String raw = client.summary(language, title);
                if (raw == null) {
                    continue;
                }
                JsonNode page = json.readTree(raw);
                String extract = shorten(page.path("extract").asString(""));
                if (extract.isBlank()) {
                    continue;
                }
                String url = page.path("content_urls").path("desktop").path("page").asString("");
                if (!url.startsWith("https://")) {
                    url = "https://" + language + ".wikipedia.org/wiki/" + title.replace(' ', '_');
                }
                return Optional.of(new WikiSummary(id, page.path("title").asString(title), extract, language, url, languages,
                        "CC BY-SA 4.0"));
            }
            return Optional.empty();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new WikiUnavailableException("Wikipedia ist gerade nicht erreichbar.", e);
        }
    }

    /** Auf höchstens {@value #MAX_EXTRACT} Zeichen kürzen, möglichst auf ganze Sätze. */
    static String shorten(String text) {
        String t = Sentences.clean(text);
        if (t.length() <= MAX_EXTRACT) {
            return t;
        }
        String whole = Sentences.first(t, MAX_EXTRACT);
        if (whole.length() <= MAX_EXTRACT) {
            return whole;
        }
        String head = t.substring(0, MAX_EXTRACT);
        return head.substring(0, head.lastIndexOf(' ')) + " …";
    }
}
