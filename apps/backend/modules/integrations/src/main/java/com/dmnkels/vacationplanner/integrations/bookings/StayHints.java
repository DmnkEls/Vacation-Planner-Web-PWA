package com.dmnkels.vacationplanner.integrations.bookings;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Was der Text einer Unterkunftsbestätigung über Verpflegung, Ort und Kreuzfahrt verrät – mit Regeln, ohne
 * Sprachmodell. Lieber nichts als etwas Falsches: Ohne klaren Treffer bleibt der Wert leer.
 */
final class StayHints {

    private StayHints() {
    }

    // Reihenfolge zählt: „All Inclusive“ vor Vollpension vor Halbpension vor Frühstück
    private static final Pattern ALL_INCLUSIVE = Pattern.compile("(?iu)\\b(all[- ]?inclusive|alles inklusive|ultra all inclusive)\\b");
    private static final Pattern FULL_BOARD = Pattern.compile("(?iu)\\b(vollpension|full board|pension compl[eè]te)\\b");
    private static final Pattern HALF_BOARD = Pattern.compile("(?iu)\\b(halbpension|half board|demi-pension|media pensi[oó]n|meia pens[aã]o)\\b");
    private static final Pattern BREAKFAST = Pattern.compile("(?iu)(fr[üu]hst[üu]ck\\s*(inklusive|inkl\\.?|inbegriffen|enthalten)"
            + "|(mit|inkl\\.?|inklusive)\\s+fr[üu]hst[üu]ck|[üu]bernachtung mit fr[üu]hst[üu]ck|breakfast (included|incl\\.?)"
            + "|(with|incl\\.?|including) breakfast|bed\\s*(&|and)\\s*breakfast|pequeno[- ]almo[cç]o inclu[ií]do|desayuno incluido)");
    /** „ohne Frühstück“, „Frühstück nicht inklusive“ – dann ist es eben kein Frühstück. */
    private static final Pattern NO_BREAKFAST = Pattern.compile("(?iu)(ohne fr[üu]hst[üu]ck|fr[üu]hst[üu]ck\\s*(nicht|kein)"
            + "|breakfast (not included|excluded)|without breakfast|room only|nur [üu]bernachtung)");
    private static final Pattern NO_MEALS = Pattern.compile("(?iu)(ohne verpflegung|keine verpflegung|room only|nur [üu]bernachtung)");
    private static final Pattern CRUISE = Pattern.compile("(?iu)(schiffspass|kreuzfahrt|an bord (der|des|von)|einschiffung|"
            + "ausschiffung|kabinennummer|kabine\\s*(nr|nummer)|(?<!(?<!\\p{L})(?:canal|sunset|harbou?r|dinner|lunch|catamaran|sightseeing) )cruise|embarkation|disembarkation|boarding pass.*ship|(?<!\\p{L})(?:seetage?|auf see|landausfl[üu]ge?|schiffsreise|at sea)(?!\\p{L}))");
    /** Postleitzahl und Ort am Ende einer Adresse: „8400-453 Carvoeiro“, „1200-385 Lissabon“, „10115 Berlin“, „SW1A 1AA London“. */
    private static final Pattern POSTCODE_TOWN = Pattern.compile("(?:\\b\\d{4,5}(?:-\\d{3})?|\\b[A-Z]{1,2}\\d[A-Z\\d]?\\s\\d[A-Z]{2})\\s+"
            + "([\\p{L}][\\p{L}'’ .-]{1,60}?)\\s*(?:,|$)");

    /** Verpflegung als Name der Stufe (BREAKFAST, HALF_BOARD …) oder {@code null}, wenn der Text nichts sagt. */
    static String board(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (ALL_INCLUSIVE.matcher(text).find()) {
            return "ALL_INCLUSIVE";
        }
        if (FULL_BOARD.matcher(text).find()) {
            return "FULL_BOARD";
        }
        if (HALF_BOARD.matcher(text).find()) {
            return "HALF_BOARD";
        }
        if (NO_BREAKFAST.matcher(text).find()) {
            return "NONE";
        }
        if (BREAKFAST.matcher(text).find()) {
            return "BREAKFAST";
        }
        return NO_MEALS.matcher(text).find() ? "NONE" : null;
    }

    /** Wahr, wenn der Beleg eine Kreuzfahrt bzw. einen Schiffspass beschreibt. */
    static boolean isCruise(String text) {
        return text != null && CRUISE.matcher(text).find();
    }

    /** Der Ort aus einer Adresse, z. B. „Carvoeiro“ aus „Rua X 1, 8400-453 Carvoeiro, Portugal“; sonst {@code null}. */
    static String town(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        Matcher m = POSTCODE_TOWN.matcher(address.replaceAll("\\s+", " ").trim());
        String town = null;
        while (m.find()) {
            town = m.group(1).trim();
        }
        if (town == null || town.length() < 2) {
            return null;
        }
        return town.toLowerCase(Locale.ROOT).equals(town) ? null : town; // nur Großgeschriebenes ist ein Ortsname
    }
}
