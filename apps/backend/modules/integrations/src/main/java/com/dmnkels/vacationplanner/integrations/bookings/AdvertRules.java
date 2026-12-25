package com.dmnkels.vacationplanner.integrations.bookings;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Werbung nennt Flüge, Zeiten und Preise und sieht für ein Sprachmodell aus wie eine Buchung. Erkennbar ist sie daran, dass sie
 * wirbt, nichts bestätigt und keine Buchungsnummer hat.
 */
final class AdvertRules {

    private static final Pattern PITCH = Pattern.compile("(?iu)jetzt (?:buchen|sichern|zugreifen|sparen)|buchbar (?:bis|ab|vom)|"
            + "angebot(?:e|s)?(?!\\p{L})|newsletter|abmelden|abbestellen|(?<!\\p{L})sparen|rabatt|gutschein|solange (?:der )?vorrat|"
            + "(?<!\\p{L})ab (?:nur )?\\d{1,4}(?:[.,]\\d{2})?\\s?(?:€|eur)|book now|limited offer|special offer|unsubscribe|(?<!\\p{L})(?:deals?|sale)(?!\\p{L})");
    private static final Pattern CONFIRMS = Pattern.compile("(?iu)best[äa]tigt|bestätigung|(?<!\\p{L})gebucht(?!\\p{L})|(?:deine|ihre|eure) (?:buchung|reservierung|reise|bestellung|tickets?)|"
            + "confirmed|confirmation|your (?:booking|reservation|trip|order|tickets?)|rechnung|e-?ticket|boarding|fahrkarte|voucher");

    private AdvertRules() {
    }

    static boolean isAdvert(String text, BookingFacts facts) {
        if (text == null || !facts.references().isEmpty() || CONFIRMS.matcher(text).find()) {
            return false;
        }
        Set<String> pitches = new HashSet<>();
        Matcher m = PITCH.matcher(text);
        while (m.find()) {
            pitches.add(m.group().toLowerCase(Locale.ROOT).replaceAll("[\\d.,\\s]+.*", ""));
        }
        return pitches.size() >= 2;
    }
}
