package com.dmnkels.vacationplanner.integrations.restaurants;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Küchenbezeichnungen: OSM-Codes ({@code cuisine=italian;pizza}) als deutsche Wörter – unbekannte Codes bleiben lesbar. */
public final class Cuisines {

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("italian", "italienisch"), Map.entry("pizza", "Pizza"), Map.entry("pasta", "Pasta"),
            Map.entry("regional", "regional"), Map.entry("local", "lokal"), Map.entry("international", "international"),
            Map.entry("burger", "Burger"), Map.entry("american", "amerikanisch"), Map.entry("steak_house", "Steakhaus"),
            Map.entry("seafood", "Fisch und Meeresfrüchte"), Map.entry("fish", "Fisch"), Map.entry("sushi", "Sushi"),
            Map.entry("japanese", "japanisch"), Map.entry("chinese", "chinesisch"), Map.entry("vietnamese", "vietnamesisch"),
            Map.entry("thai", "thailändisch"), Map.entry("asian", "asiatisch"), Map.entry("indian", "indisch"),
            Map.entry("kebab", "Döner"), Map.entry("turkish", "türkisch"), Map.entry("greek", "griechisch"),
            Map.entry("mediterranean", "mediterran"), Map.entry("french", "französisch"), Map.entry("spanish", "spanisch"),
            Map.entry("portuguese", "portugiesisch"), Map.entry("german", "deutsch"), Map.entry("austrian", "österreichisch"),
            Map.entry("swiss", "schweizerisch"), Map.entry("mexican", "mexikanisch"), Map.entry("coffee_shop", "Café"),
            Map.entry("ice_cream", "Eis"), Map.entry("bakery", "Bäckerei"), Map.entry("sandwich", "Sandwiches"),
            Map.entry("chicken", "Hähnchen"), Map.entry("noodle", "Nudelgerichte"), Map.entry("ramen", "Ramen"),
            Map.entry("vegetarian", "vegetarisch"), Map.entry("vegan", "vegan"), Map.entry("barbecue", "Grill"),
            Map.entry("donut", "Donuts"), Map.entry("deli", "Feinkost"), Map.entry("diner", "Diner"));

    private Cuisines() {
    }

    /** Zerlegt {@code cuisine} in Kleinbuchstaben-Codes; „italian; Pizza“ → [italian, pizza]. */
    public static List<String> codes(String cuisineTag) {
        if (cuisineTag == null || cuisineTag.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(cuisineTag.split("[;,]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    /** Ein Code als Wort: „italienisch“ – Unbekannte werden nur lesbar gemacht („fusion_cuisine“ → „Fusion cuisine“). */
    public static String label(String code) {
        String known = LABELS.get(code);
        if (known != null) {
            return known;
        }
        String humanized = code.replace('_', ' ').trim();
        return humanized.isEmpty() ? code : Character.toUpperCase(humanized.charAt(0)) + humanized.substring(1);
    }

    /** Alle Küchen eines Betriebs, kommagetrennt; {@code null}, wenn OSM nichts weiß. */
    public static String label(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        return String.join(", ", codes.stream().map(Cuisines::label).toList());
    }
}
