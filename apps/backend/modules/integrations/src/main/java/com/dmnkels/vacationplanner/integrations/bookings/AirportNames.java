package com.dmnkels.vacationplanner.integrations.bookings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Flughafen-Code zu einem Ortsnamen: Reiseveranstalter schreiben „Frankfurt – Mauritius“ statt „FRA – MRU“. Die Liste
 * ({@code bookings/airport-names.csv}) enthält nur eindeutige Namen; bei „London“ bleibt der Flughafen offen.
 */
final class AirportNames {

    private static final Map<String, String> CODES = load();

    private AirportNames() {
    }

    /** „Köln/Bonn“ → CGN, „Flughafen Frankfurt am Main (Terminal 1)“ → FRA; leer, wenn der Name fehlt oder mehrdeutig ist. */
    static Optional<String> code(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        String whole = CODES.get(key(name));
        if (whole != null) {
            return Optional.of(whole);
        }
        for (String part : name.split("[,(;|]")) {
            String code = CODES.get(key(part));
            if (code != null) {
                return Optional.of(code);
            }
        }
        return Optional.empty();
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}\\p{M}]+");

    /** Der Ort zu diesem Code, wie ihn der Text schreibt: „Palma de Mallorca“ für PMI. Leer, wenn der Code selbst dort steht. */
    static Optional<String> placeIn(String text, String code) {
        String name = hasCode(text, code) ? null : nameIn(text, code).orElse(null);
        if (name == null) {
            return Optional.empty();
        }
        String[] wanted = name.split(" ");
        List<MatchResult> words = WORD.matcher(text).results().toList();
        for (int i = 0; i + wanted.length <= words.size(); i++) {
            int k = 0;
            while (k < wanted.length && key(words.get(i + k).group()).equals(wanted[k])) {
                k++;
            }
            if (k == wanted.length) {
                return Optional.of(text.substring(words.get(i).start(), words.get(i + k - 1).end()).replaceAll("\\s+", " "));
            }
        }
        return Optional.empty();
    }

    /** „FRA“ steht im Text, aber nicht nur als Teil von „FRAU“. */
    static boolean hasCode(String text, String code) {
        return Pattern.compile("(?<![A-Za-z])" + Pattern.quote(code) + "(?![A-Za-z])").matcher(text == null ? "" : text).find();
    }

    /** Der Name, der zu diesem Code im Text steht – für den Hinweis, woraus der Code abgeleitet ist. */
    static Optional<String> nameIn(String text, String code) {
        String haystack = " " + key(text) + " ";
        return CODES.entrySet().stream().filter(e -> e.getValue().equals(code) && haystack.contains(" " + e.getKey() + " "))
                .map(Map.Entry::getKey).max((a, b) -> Integer.compare(a.length(), b.length()));
    }

    static Map<String, String> all() {
        return CODES;
    }

    private static String key(String name) {
        return Normalizer.normalize(name.toLowerCase(Locale.ROOT).replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
                        .replace("ø", "o"), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("(?<!\\p{L})(internationaler|international|intl|flughafen|airport|aeroport|aeropuerto|aeroporto|terminal\\s*\\w+|t\\d)(?!\\p{L})", " ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static Map<String, String> load() {
        Map<String, String> codes = new LinkedHashMap<>();
        try (InputStream in = AirportNames.class.getResourceAsStream("/bookings/airport-names.csv");
             BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] entry = line.split(";", 2);
                for (String name : entry[1].split("\\|")) {
                    codes.put(key(name), entry[0]);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return codes;
    }
}
