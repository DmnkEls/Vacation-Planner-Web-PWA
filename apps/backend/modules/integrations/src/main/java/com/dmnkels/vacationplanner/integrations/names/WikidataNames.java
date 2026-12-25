package com.dmnkels.vacationplanner.integrations.names;

import com.dmnkels.vacationplanner.integrations.wiki.WikiClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lesbarer Name aus Wikidata (#146-Folge): Steht der Name in fremder Schrift dort genau so, gilt die deutsche (sonst
 * englische) Bezeichnung – „金閣寺“ heißt dann „Kinkaku-ji“, ohne dass ein Modell raten muss.
 */
@Component
public class WikidataNames {

    /** Schrift → Sprachen, in denen gesucht wird; die erste passende Schrift zählt (Kana vor chinesischen Zeichen). */
    private static final Map<Pattern, List<String>> SCRIPTS = new LinkedHashMap<>();

    static {
        script("\\p{IsHiragana}|\\p{IsKatakana}", "ja");
        script("\\p{IsHan}", "ja", "zh");
        script("\\p{IsHangul}", "ko");
        script("\\p{IsThai}", "th");
        script("\\p{IsCyrillic}", "ru", "bg", "uk", "sr");
        script("\\p{IsGreek}", "el");
        script("\\p{IsArabic}", "ar", "fa");
        script("\\p{IsHebrew}", "he");
        script("\\p{IsGeorgian}", "ka");
        script("\\p{IsArmenian}", "hy");
        script("\\p{IsDevanagari}", "hi", "ne");
        script("\\p{IsKhmer}", "km");
        script("\\p{IsLao}", "lo");
        script("\\p{IsMyanmar}", "my");
        script("\\p{IsSinhala}", "si");
    }

    /** „Kette Ort店“: japanische Filialnamen, z. B. „一蘭 渋谷店“. */
    private static final Pattern BRANCH = Pattern.compile("(.+?)\\s+(\\S+)店");
    private static final Pattern READABLE = Pattern.compile("[\\p{IsLatin}\\p{IsCommon}\\p{IsInherited}]*\\p{IsLatin}[\\p{IsLatin}\\p{IsCommon}\\p{IsInherited}]*");

    /** Seiten, die nur mehrere gleichnamige Dinge auflisten: Ihre Bezeichnung ist oft verkürzt. */
    private static final Pattern NO_THING = Pattern.compile("(?i)begriffsklärung|disambiguation");

    private final WikiClient wiki;
    private final ObjectMapper json;

    public WikidataNames(WikiClient wiki, ObjectMapper json) {
        this.wiki = wiki;
        this.json = json;
    }

    /** Leer, wenn der Name dort nicht genau so steht. Wirft, wenn Wikidata nicht antwortet. */
    public Optional<String> find(String name) {
        Optional<String> whole = exact(name);
        Matcher branch = BRANCH.matcher(Normalizer.normalize(name, Normalizer.Form.NFKC).trim());
        if (whole.isPresent() || !branch.matches()) {
            return whole;
        }
        return exact(branch.group(1)).map(chain -> chain
                + (branch.group(2).equals("本") ? "" : exact(branch.group(2)).map(place -> " " + place).orElse("")));
    }

    private Optional<String> exact(String name) {
        String wanted = key(name);
        if (wanted.length() < 2) {
            return Optional.empty();
        }
        for (String language : languages(name)) {
            for (JsonNode hit : json.readTree(wiki.search(language, name)).path("search")) {
                String label = hit.path("label").asString("").trim();
                if (NO_THING.matcher(hit.path("description").asString("")).find()) {
                    continue;
                }
                if (key(hit.path("match").path("text").asString("")).equals(wanted) && readable(label)) {
                    return Optional.of(label);
                }
            }
        }
        return Optional.empty();
    }

    static List<String> languages(String name) {
        return SCRIPTS.entrySet().stream().filter(s -> s.getKey().matcher(name).find()).findFirst().map(Map.Entry::getValue).orElse(List.of());
    }

    /** Nur lateinische Schrift, mit mindestens einem Buchstaben. */
    static boolean readable(String text) {
        return READABLE.matcher(text).matches();
    }

    /** Vergleichsform: Schreibvarianten, Leer- und Trennzeichen spielen keine Rolle. */
    static String key(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}・·–—「」『』()]", "");
    }

    private static void script(String characters, String... languages) {
        SCRIPTS.put(Pattern.compile(characters), List.of(languages));
    }
}
