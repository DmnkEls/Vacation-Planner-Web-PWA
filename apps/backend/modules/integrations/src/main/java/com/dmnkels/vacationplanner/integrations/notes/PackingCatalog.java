package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.briefing.CountryFacts;
import com.dmnkels.vacationplanner.integrations.notes.PackingSuggestions.PackingSuggestion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Packvorschläge aus einem festen Katalog (#115). Anlass und Begründung stammen aus der Reise selbst: Klima, Dauer,
 * Steckdosen des Ziellandes ({@link CountryFacts}) und die Art der geplanten Aktivitäten. Kein Satz kommt vom Modell.
 */
final class PackingCatalog {

    /** Arten von Aktivitäten mit Beispielen – die Auswahl, aus der das Modell zuordnet. */
    static final Map<String, String> KINDS = kinds();
    /** Nichts davon oder unklar: dafür gibt es keinen Vorschlag. */
    static final String OTHER = "anderes";

    /** Lage der Reise; was unbekannt ist, ist {@code null}. {@code rain} von {@code days} Tagen mit Regen. */
    record Trip(String country, Integer nights, Integer day, Integer night, Integer rain, Integer days) {
    }

    private record Item(int priority, String name, String reason) {
    }

    /** In diesen Ländern zieht man in Tempeln die Schuhe aus; bedeckte Schultern verlangt man in Japan und Korea dort nicht. */
    private static final Set<String> SHOES_OFF = Set.of("JP", "KR", "TH", "VN", "KH", "LA", "MM", "ID", "MY", "IN", "LK", "NP", "TR", "MA", "EG", "AE");
    private static final Set<String> NO_COVER = Set.of("JP", "KR", "CN");
    private static final Pattern DAY = Pattern.compile("tagsüber (-?\\d{1,2}) °C");
    private static final Pattern NIGHT = Pattern.compile("nachts (-?\\d{1,2}) °C");
    private static final Pattern RAIN = Pattern.compile("Regen an (\\d{1,3}) von (\\d{1,3}) Tagen");
    private static final Pattern EVENING = Pattern.compile("(?iu)oper|op[ée]ra|theater|teatr|th[ée]âtre|kon[zc]ert|concert|concierto|ballett?|musical|rooftop|skybar|gala|dinner|show|club|casino|restaurant|silvester");
    private static final Map<String, String> COUNTRIES = countries();

    private PackingCatalog() {
    }

    /** {@code climate} wie die App es schickt: „tagsüber 24 °C, nachts 15 °C, Regen an 3 von 7 Tagen“. */
    static Trip trip(String destination, Integer nights, String climate) {
        String text = climate == null ? "" : climate;
        return new Trip(country(destination), nights, number(DAY, text, 1), number(NIGHT, text, 1), number(RAIN, text, 1), number(RAIN, text, 2));
    }

    /** Höchstens {@code max} Vorschläge, das Wichtigste zuerst; {@code kinds} ordnet jeder Aktivität ihre Art zu. */
    static List<PackingSuggestion> suggest(Trip trip, Map<String, String> kinds, List<String> existing, int max) {
        List<Item> items = new ArrayList<>();
        adapter(trip, items);
        climate(trip, items);
        kinds.forEach((title, kind) -> activity(trip, "„" + shorten(title) + "“", kind, items));
        if (trip.nights() != null && trip.nights() >= 7) {
            items.add(new Item(3, "Reisewaschmittel", trip.nights() + " Nächte – so lässt sich unterwegs waschen"));
        }
        items.sort(Comparator.comparingInt(Item::priority)); // stabil: innerhalb einer Stufe bleibt die Reihenfolge
        List<String> have = new ArrayList<>(existing.stream().map(PackingSuggestions::norm).filter(s -> !s.isEmpty()).toList());
        List<PackingSuggestion> out = new ArrayList<>();
        for (Item item : items) {
            String n = PackingSuggestions.norm(item.name());
            if (out.size() < max && have.stream().noneMatch(h -> h.contains(n) || n.contains(h))) {
                have.add(n);
                out.add(new PackingSuggestion(item.name(), item.reason()));
            }
        }
        return out;
    }

    private static void adapter(Trip trip, List<Item> items) {
        CountryFacts facts = CountryFacts.of(trip.country());
        if (facts != null && facts.needsAdapter()) {
            String types = String.join(" und ", facts.plugs());
            items.add(new Item(1, "Reiseadapter Typ " + facts.plugs().getFirst(),
                    Locale.of("", trip.country()).getDisplayCountry(Locale.GERMAN) + ": Steckdosen Typ " + types));
        }
    }

    private static void climate(Trip trip, List<Item> items) {
        Integer day = trip.day();
        Integer night = trip.night();
        String usual = "Im Schnitt " + (day == null ? "" : "tagsüber " + day + " °C") + (day == null || night == null ? "" : ", ")
                + (night == null ? "" : "nachts " + night + " °C");
        if (trip.rain() != null && trip.days() != null && trip.days() > 0) {
            double share = (double) trip.rain() / trip.days();
            String reason = "Im Schnitt Regen an " + trip.rain() + " von " + trip.days() + " Tagen";
            if (share >= 0.3) {
                items.add(new Item(1, "Regenjacke", reason));
                items.add(new Item(2, "Regenschirm", reason));
            } else if (share >= 0.15) {
                items.add(new Item(1, "Regenschirm", reason));
            }
        }
        if (day != null && day <= 12 || night != null && night <= 5) {
            items.add(new Item(1, "Warme Jacke", usual));
            if (day != null && day <= 7 || night != null && night <= 2) {
                items.add(new Item(1, "Mütze, Schal und Handschuhe", usual));
            }
            if (day != null && day <= 3) {
                items.add(new Item(2, "Thermounterwäsche", usual));
            }
        } else if (night != null && night <= 15) {
            items.add(new Item(2, "Pullover oder Strickjacke", usual));
        }
        if (day != null && day >= 20) {
            items.add(new Item(1, "Sonnencreme", usual));
            items.add(new Item(2, "Sonnenbrille", usual));
        }
        if (day != null && day >= 25) {
            items.add(new Item(2, "Sonnenhut", usual));
            items.add(new Item(2, "Trinkflasche", usual));
        }
    }

    private static void activity(Trip trip, String title, String kind, List<Item> items) {
        String forIt = "Für " + title;
        switch (kind) {
            case "baden" -> {
                items.add(new Item(1, "Badesachen", forIt));
                items.add(new Item(2, "Großes Handtuch", forIt));
            }
            case "boot" -> {
                items.add(new Item(1, "Windjacke", forIt + " – auf dem Wasser ist es windig"));
                items.add(new Item(2, "Mittel gegen Seekrankheit", forIt));
            }
            case "wandern" -> {
                items.add(new Item(1, "Wanderschuhe", forIt));
                items.add(new Item(2, "Tagesrucksack", forIt));
                items.add(new Item(3, "Blasenpflaster", forIt));
            }
            case "ski" -> {
                items.add(new Item(1, "Mütze, Schal und Handschuhe", forIt));
                items.add(new Item(2, "Thermounterwäsche", forIt));
            }
            case "rad" -> items.add(new Item(1, "Fahrradhelm", forIt));
            case "tempel" -> {
                if (SHOES_OFF.contains(trip.country() == null ? "" : trip.country())) {
                    items.add(new Item(2, "Schuhe zum schnellen Ausziehen", forIt + " – drinnen oft ohne Schuhe"));
                }
                if (!NO_COVER.contains(trip.country() == null ? "" : trip.country())) {
                    items.add(new Item(1, "Leichtes Tuch", forIt + " – Schultern und Knie bedecken"));
                }
            }
            case "ausgehen" -> {
                if (EVENING.matcher(title).find()) { // ein „Ausflug“ ist kein Ausgehen
                    items.add(new Item(1, "Schicke Kleidung", forIt));
                }
            }
            case "markt" -> items.add(new Item(2, "Stoffbeutel", forIt));
            case "camping" -> {
                items.add(new Item(1, "Schlafsack", forIt));
                items.add(new Item(1, "Stirnlampe", forIt));
                items.add(new Item(2, "Mückenschutz", forIt));
            }
            case "stadt" -> items.add(new Item(2, "Bequeme Schuhe", forIt));
            default -> {
                // Museum, Essen, anderes: dafür braucht es nichts Besonderes
            }
        }
    }

    /** Titel für die Begründung: höchstens 60 Zeichen, an einer Wortgrenze gekürzt. */
    static String shorten(String title) {
        if (title.length() <= 60) {
            return title;
        }
        int space = title.lastIndexOf(' ', 59);
        return title.substring(0, space > 20 ? space : 59).replaceAll("[\\s,;:(–-]+$", "") + "…";
    }

    /** Land aus dem Reiseziel: Die Ortssuche hängt es an („Tokio, Japan“). Unbekannt heißt: kein Vorschlag zum Adapter. */
    static String country(String destination) {
        if (destination == null) {
            return null;
        }
        String last = destination.substring(destination.lastIndexOf(',') + 1).trim();
        return COUNTRIES.get(PackingSuggestions.norm(last));
    }

    private static Map<String, String> countries() {
        Map<String, String> out = new HashMap<>();
        for (String code : Locale.getISOCountries()) {
            out.put(PackingSuggestions.norm(Locale.of("", code).getDisplayCountry(Locale.GERMAN)), code);
        }
        Map.of("USA", "US", "Vereinigte Staaten von Amerika", "US", "Großbritannien", "GB", "England", "GB", "Schottland", "GB",
                "Wales", "GB", "Nordirland", "GB", "Tschechische Republik", "CZ", "Holland", "NL", "Volksrepublik China", "CN")
                .forEach((name, code) -> out.put(PackingSuggestions.norm(name), code));
        return Map.copyOf(out);
    }

    private static Map<String, String> kinds() {
        Map<String, String> k = new LinkedHashMap<>();
        k.put("baden", "Strand, Schwimmen, Therme, Schnorcheln, Surfen");
        k.put("boot", "Bootstour, Kajak, Fähre, Walbeobachtung");
        k.put("wandern", "Berge, Natur, Aussichtspunkt, Schlucht, Wanderweg");
        k.put("ski", "Schnee, Skifahren, Kälte");
        k.put("rad", "Radfahren");
        k.put("tempel", "Tempel, Schrein, Moschee, Kirche, Kloster");
        k.put("museum", "Museum, Ausstellung, Schloss");
        k.put("ausgehen", "Oper, Theater, Konzert, feines Restaurant");
        k.put("markt", "Markt, Einkaufen");
        k.put("essen", "Essen, Café, Bar, Kochkurs");
        k.put("camping", "Zelten, Übernachten im Freien");
        k.put("stadt", "Stadtbummel, Sehenswürdigkeit, Park");
        k.put(OTHER, "nichts davon oder unklar");
        return Collections.unmodifiableMap(k);
    }

    private static Integer number(Pattern pattern, String text, int group) {
        Matcher m = pattern.matcher(text);
        return m.find() ? Integer.valueOf(m.group(group)) : null;
    }
}
