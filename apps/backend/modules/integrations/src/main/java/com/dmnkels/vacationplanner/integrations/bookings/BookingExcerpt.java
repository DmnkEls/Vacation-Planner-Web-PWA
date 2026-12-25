package com.dmnkels.vacationplanner.integrations.bookings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * Was vom Beleg ans Sprachmodell geht: alles, solange er kurz ist, sonst die Zeilen mit Fakten und ihre Umgebung. Ein Beleg,
 * der länger ist als der Kontext des Modells, würde gar nicht ausgewertet, und auf dem NAS kostet jede Zeile Lesezeit.
 */
final class BookingExcerpt {

    /** Zusammen mit Aufgabe und Antwort bleibt damit Luft im Kontext von 4096 Token. */
    static final int MAX_TOKENS = 1900;
    private static final int LONG_LINE = 200;

    /** @param complete ob alle Zeilen mit Datum, Uhrzeit oder Nummer dabei sind */
    record Excerpt(String text, boolean complete) {
    }

    private static final Pattern WHEN = Pattern.compile("(?iu)(?<!\\d)\\d{1,2}[.:/]\\d{1,2}(?!\\d*\\s?(?:€|eur|%|kg))|\\d{4}-\\d{2}-\\d{2}|(?<!\\d)\\d{1,2}\\.? ?(?:jan|feb|m[äa]r|apr|mai|may|jun|jul|aug|sep|o[kc]t|nov|de[zc])|"
            + "(?:jan|feb|m[äa]r|apr|mai|may|jun|jul|aug|sep|o[kc]t|nov|de[zc])\\p{L}*\\.? \\d{1,2}(?!\\d)|(?<!\\d)\\d{1,2} ?uhr");
    private static final Pattern NUMBER = Pattern.compile("(?iu)(buchung|reserv|auftrag|vorgang|bestell|booking|confirmation|pnr|locator|fahrschein|ticket)\\p{L}*[^\\n]{0,30}\\d|"
            + "(?-i:(?<![\\p{L}\\d])[A-Z][A-Z0-9]\\s?\\d{2,4}(?!\\d))");
    private static final Pattern SUBJECT = Pattern.compile("(?iu)hotel|unterkunft|apartment|ferienwohnung|pension|resort|check-?\\s?(?:in|out)|anreise|abreise|arrival|departure|abflug|ankunft|"
            + "abfahrt|hinflug|r[üu]ckflug|flug|flight|flughafen|airport|bahnhof|hbf|station|hafen|port|abholung|r[üu]ckgabe|pick-?up|drop-?off|mietwagen|einlass|beginn|adresse|address|"
            + "kreuzfahrt|schiff|kabine|gesamt|total|route|strecke|von|nach");
    private static final Pattern SMALL_PRINT = Pattern.compile("(?iu)f[äa]llig|anzahlung|restzahlung|iban|bic|steuer|stornier|r[üu]cktritt|bedingung|datenschutz|haft|versicher|widerruf|https?:|www\\.|"
            + "gesch[äa]ftsf[üu]hr|handelsregister|ust-?id|impressum|newsletter|gep[äa]ck|kundenservice|service-?center|hotline");

    private BookingExcerpt() {
    }

    static Excerpt of(String text) {
        return of(text, MAX_TOKENS);
    }

    static Excerpt of(String text, int budget) {
        List<String> lines = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            // Kopf- und Fußzeilen stehen auf jeder Seite; einmal reicht
            if (!line.isEmpty() && (line.length() < 12 || seen.add(line))) {
                lines.add(line);
            }
        }
        if (tokens(lines) <= budget) {
            return new Excerpt(String.join("\n", lines), true);
        }
        double[] own = lines.stream().mapToDouble(BookingExcerpt::score).toArray();
        double[] score = new double[own.length];
        for (int i = 0; i < own.length; i++) {
            score[i] = own[i] + (i < 8 ? 1 : 0);
            for (int near = Math.max(0, i - 2); near <= Math.min(own.length - 1, i + 2); near++) {
                score[i] = Math.max(score[i], own[near] - (near == i ? 0 : Math.abs(near - i) == 1 ? 1.5 : 2.5));
            }
        }
        boolean[] keep = new boolean[own.length];
        boolean complete = true;
        double used = 0;
        for (int i : IntStream.range(0, own.length).boxed().sorted(Comparator.comparingDouble((Integer i) -> -score[i]).thenComparing(i -> i)).toList()) {
            double cost = tokens(shorten(lines.get(i)));
            if (used + cost <= budget && score[i] > 0) {
                keep[i] = true;
                used += cost;
            } else if (own[i] >= 4) {
                complete = false;
            }
        }
        return new Excerpt(String.join("\n", IntStream.range(0, own.length).filter(i -> keep[i]).mapToObj(i -> shorten(lines.get(i))).toList()), complete);
    }

    private static double score(String line) {
        double score = 0;
        if (WHEN.matcher(line).find()) {
            score += 4;
        }
        if (NUMBER.matcher(line).find()) {
            score += 3;
        }
        if (SUBJECT.matcher(line).find()) {
            score += line.length() < 120 ? 2 : 1;
        }
        return SMALL_PRINT.matcher(line).find() ? score - 4 : score;
    }

    /** Eine lange Zeile auf die Umgebung des ersten Fakts kürzen. */
    private static String shorten(String line) {
        if (line.length() <= LONG_LINE) {
            return line;
        }
        Matcher m = WHEN.matcher(line);
        int from = m.find() ? Math.max(0, Math.min(m.start() - LONG_LINE / 2, line.length() - LONG_LINE)) : 0;
        return line.substring(from, from + LONG_LINE);
    }

    private static double tokens(List<String> lines) {
        return lines.stream().mapToDouble(BookingExcerpt::tokens).sum();
    }

    /** Geschätzt an den echten Zahlen von qwen3.5: Ziffern zählen einzeln, von Wörtern gehen etwa vier Buchstaben in ein Token. */
    static double tokens(String line) {
        long digits = line.chars().filter(Character::isDigit).count();
        return 1.7 + digits * 1.4 + (line.length() - digits) * 0.26;
    }
}
