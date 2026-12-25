package com.dmnkels.vacationplanner.integrations;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zerlegt Fließtext aus Wikipedia und Wikivoyage in ganze Sätze. Punkte hinter Abkürzungen, einzelnen Buchstaben und
 * Ordnungszahlen („St. Ignatius“, „z. B.“, „18. Jahrhundert“) beenden keinen Satz, Klammern bleiben zusammen.
 */
public final class Sentences {

    private static final Pattern END = Pattern.compile("[.!?][\"“”)]?\\s+(?=[\\p{Lu}„\"(])");
    private static final Pattern ABBREVIATION = Pattern.compile("(?:^|[\\s(„\"])(?:st|sta|sto|hl|dr|prof|ca|bzw|nr|no|str|mt|mio|mrd|evtl|ggf|inkl|incl|exkl|bspw|insb|geb|gest|gegr|ehem|tägl|"
            + "sog|vgl|etc|usw|max|min|lat|jap|span|port|engl|franz|ital|chr|jh|abb|mr|mrs|ms|jr|sr|vs|gen|col|\\p{L}|\\d{1,2})\\.$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Sentences() {
    }

    /** Alle Sätze der Reihe nach; ein Zeilenumbruch beendet jeden Satz. */
    public static List<String> of(String text) {
        List<String> out = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            String line = clean(raw);
            int start = 0;
            Matcher m = END.matcher(line);
            while (m.find()) {
                String sentence = line.substring(start, m.end()).trim();
                boolean abbreviation = line.charAt(m.start()) == '.' && ABBREVIATION.matcher(line.substring(start, m.start() + 1)).find();
                if (abbreviation || count(sentence, '(') > count(sentence, ')')) {
                    continue;
                }
                out.add(sentence);
                start = m.end();
            }
            if (start < line.length()) {
                out.add(line.substring(start).trim());
            }
        }
        return out;
    }

    /** So viele ganze Sätze vom Anfang, wie in {@code max} Zeichen passen; der erste kommt immer ganz mit. */
    public static String first(String text, int max) {
        StringBuilder out = new StringBuilder();
        for (String sentence : of(text.replaceAll("\\R", " "))) {
            if (!out.isEmpty() && out.length() + 1 + sentence.length() > max) {
                break;
            }
            out.append(out.isEmpty() ? "" : " ").append(sentence);
        }
        return out.toString();
    }

    /** Geschützte und mehrfache Leerzeichen zu einem, weiche Trennzeichen weg. */
    public static String clean(String text) {
        return text.replace("\u00AD", "").replaceAll("[\\s\\u00A0\\u202F]+", " ").trim();
    }

    private static long count(String text, char c) {
        return text.chars().filter(x -> x == c).count();
    }
}
