package com.dmnkels.vacationplanner.integrations.briefing;

import com.dmnkels.vacationplanner.integrations.restaurants.OverpassClient;
import com.dmnkels.vacationplanner.integrations.wiki.WikiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reise-Briefing für einen Ort (#118, Stufe 1 ohne LLM): Land über OpenStreetMap ({@code is_in}), feste Daten aus
 * {@link CountryFacts}, Währung aus dem JDK und die passenden Abschnitte des Wikivoyage-Artikels (deutsch, sonst
 * englisch). Land je Ort und Abschnitte je Land bleiben im Speicher (Abschnitte 30 Tage).
 */
@Service
public class BriefingService {

    private static final Logger log = LoggerFactory.getLogger(BriefingService.class);
    static final Duration KEEP = Duration.ofDays(30);
    static final int MAX_SECTION = 1500;
    static final int MAX_SECTIONS = 6;
    private static final Pattern HEADING = Pattern.compile("^(={2,3})\\s*(.+?)\\s*\\1\\s*$", Pattern.MULTILINE);
    /** Abschnitte, die für Reisende vor Ort zählen – deutsche und englische Wikivoyage-Überschriften. */
    private static final List<String> WANTED = List.of(
            "sicherheit", "gesundheit", "respekt", "regeln", "verhalten", "praktische hinweise", "geld", "einkaufen",
            "trinkgeld", "stay safe", "stay healthy", "respect", "money", "buy", "tipping", "cope");

    record Country(String code, String wikidata) {
    }

    private record CachedSections(List<Briefing.Section> sections, List<String> rules, Briefing.Attribution source, Instant at) {
    }

    private final OverpassClient overpass;
    private final WikiClient wiki;
    private final ObjectMapper json;
    private final Clock clock;
    private final Map<String, Country> countries = lru(2000);
    private final Map<String, CachedSections> sections = lru(300);

    private CountryRules rules;

    /** Auswahl der Verhaltensregeln (#113) – optional, damit das Briefing auch ohne läuft. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRules(CountryRules rules) {
        this.rules = rules;
    }

    public BriefingService(OverpassClient overpass, WikiClient wiki, ObjectMapper json, Clock clock) {
        this.overpass = overpass;
        this.wiki = wiki;
        this.json = json;
        this.clock = clock;
    }

    /**
     * @throws IllegalArgumentException      bei Koordinaten außerhalb der Welt
     * @throws BriefingUnavailableException  wenn sich das Land nicht bestimmen lässt
     * @return leer, wenn der Punkt in keinem Land liegt (z. B. auf hoher See)
     */
    public Optional<Briefing> briefing(double lat, double lon) {
        if (!Double.isFinite(lat) || Math.abs(lat) > 90 || !Double.isFinite(lon) || Math.abs(lon) > 180) {
            throw new IllegalArgumentException("Koordinaten müssen zwischen -90 und 90 bzw. -180 und 180 liegen.");
        }
        Country country = country(lat, lon);
        if (country == null) {
            return Optional.empty();
        }
        String currency = null;
        String currencyName = null;
        try {
            Currency c = Currency.getInstance(Locale.of("", country.code()));
            currency = c.getCurrencyCode();
            currencyName = c.getDisplayName(Locale.GERMAN);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            // Land ohne eigene Währung im JDK (z. B. Antarktis) – dann ohne Angabe
        }
        String name = Locale.of("", country.code()).getDisplayCountry(Locale.GERMAN);
        CachedSections found = sections(country);
        String hint = found == null ? "Die Reisehinweise von Wikivoyage sind gerade nicht erreichbar – später noch einmal öffnen." : null;
        Briefing.Rules machine = null;
        if (rules != null && found != null) {
            machine = rules.forCountry(country.code(), found.rules(), found.source());
        }
        return Optional.of(new Briefing(country.code(), name, currency, currencyName, CountryFacts.of(country.code()),
                found == null ? List.of() : found.sections(), found == null ? null : found.source(), hint, machine));
    }

    private Country country(double lat, double lon) {
        String key = String.format(Locale.ROOT, "%.2f:%.2f", lat, lon);
        synchronized (countries) {
            if (countries.containsKey(key)) {
                return countries.get(key);
            }
        }
        Country found;
        try {
            found = parseCountry(json.readTree(overpass.fetchCountry(lat, lon)));
        } catch (RuntimeException e) {
            throw new BriefingUnavailableException("Das Land zu diesem Ort ließ sich gerade nicht bestimmen.", e);
        }
        synchronized (countries) {
            countries.put(key, found);
        }
        return found;
    }

    static Country parseCountry(JsonNode root) {
        for (JsonNode element : root.path("elements")) {
            JsonNode tags = element.path("tags");
            String code = tags.path("ISO3166-1").asString("").trim().toUpperCase(Locale.ROOT);
            if (code.matches("[A-Z]{2}")) {
                String wikidata = tags.path("wikidata").asString("");
                return new Country(code, wikidata.matches("Q\\d+") ? wikidata : null);
            }
        }
        return null;
    }

    private CachedSections sections(Country country) {
        Instant now = clock.instant();
        synchronized (sections) {
            CachedSections hit = sections.get(country.code());
            if (hit != null && hit.at().plus(KEEP).isAfter(now)) {
                return hit;
            }
        }
        if (country.wikidata() == null) {
            return new CachedSections(List.of(), List.of(), null, now);
        }
        try {
            Found found = wikivoyage(wiki, json, country.wikidata());
            CachedSections result = found == null ? new CachedSections(List.of(), List.of(), null, now)
                    : new CachedSections(found.sections(), found.rules(), found.source(), now);
            synchronized (sections) {
                sections.put(country.code(), result);
            }
            return result;
        } catch (RuntimeException e) {
            log.warn("[briefing] Wikivoyage für {} nicht erreichbar: {}", country.code(), e.getMessage());
            synchronized (sections) {
                CachedSections old = sections.get(country.code());
                return old; // lieber alter Stand als gar keiner; null, wenn es keinen gibt
            }
        }
    }

    /** Gefundene Wikivoyage-Abschnitte mit Quelle; {@code rules}: Sätze, die eine Verhaltensregel nennen (nur deutsch). */
    record Found(List<Briefing.Section> sections, List<String> rules, Briefing.Attribution source) {
    }

    /** Wikivoyage-Artikel des Landes laden (deutsch, sonst englisch); {@code null}, wenn keiner passt. */
    static Found wikivoyage(WikiClient wiki, ObjectMapper json, String wikidata) {
        JsonNode links = json.readTree(wiki.entity(wikidata)).path("entities").path(wikidata).path("sitelinks");
        for (String language : List.of("de", "en")) {
            String title = links.path(language + "wikivoyage").path("title").asString("");
            if (title.isBlank()) {
                continue;
            }
            JsonNode pages = json.readTree(wiki.wikivoyageText(language, title)).path("query").path("pages");
            String text = "";
            for (JsonNode page : pages) {
                text = page.path("extract").asString("");
            }
            List<Briefing.Section> picked = pick(text);
            if (!picked.isEmpty()) {
                String url = "https://" + language + ".wikivoyage.org/wiki/" + title.replace(' ', '_');
                List<String> rules = language.equals("de") ? RuleSentences.of(text) : List.of();
                return new Found(picked, rules, new Briefing.Attribution(title, language, url, "CC BY-SA 4.0"));
            }
        }
        return null;
    }

    /** Zerlegt den Klartext an den Überschriften und behält die Abschnitte aus {@link #WANTED}. */
    static List<Briefing.Section> pick(String text) {
        List<Briefing.Section> result = new ArrayList<>();
        Matcher m = HEADING.matcher(text);
        List<int[]> heads = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        while (m.find()) {
            heads.add(new int[]{m.start(), m.end(), m.group(1).length()});
            titles.add(m.group(2));
        }
        for (int i = 0; i < heads.size() && result.size() < MAX_SECTIONS; i++) {
            String title = titles.get(i);
            String lower = title.toLowerCase(Locale.ROOT);
            if (WANTED.stream().noneMatch(lower::contains)) {
                continue;
            }
            int end = i + 1 < heads.size() ? heads.get(i + 1)[0] : text.length();
            String body = shorten(text.substring(heads.get(i)[1], end));
            if (body.isBlank()) { // der Text steht nur in Unterabschnitten („Regeln und Respekt“ → „Begrüßung“ …)
                body = shorten(HEADING.matcher(text.substring(heads.get(i)[1], endOfChapter(text, heads, i))).replaceAll("$2:"));
            }
            if (!body.isBlank()) {
                result.add(new Briefing.Section(title, body));
            }
        }
        return result;
    }

    /** Ende des Abschnitts samt Unterabschnitten: die nächste Überschrift derselben oder einer höheren Ebene. */
    private static int endOfChapter(String text, List<int[]> heads, int i) {
        int level = heads.get(i)[2];
        return heads.stream().skip(i + 1L).filter(h -> h[2] <= level).findFirst().map(h -> h[0]).orElse(text.length());
    }

    static String shorten(String text) {
        String t = text.replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
        if (t.length() <= MAX_SECTION) {
            return t;
        }
        String head = t.substring(0, MAX_SECTION);
        int end = Math.max(head.lastIndexOf(". "), head.lastIndexOf(".\n"));
        return (end > MAX_SECTION / 3 ? head.substring(0, end + 1) : head) + " …";
    }

    private static <V> Map<String, V> lru(int max) {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > max;
            }
        };
    }
}
