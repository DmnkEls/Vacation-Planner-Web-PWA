package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.Sentences;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Merkmale und übliche Besuchsdauer eines Orts nach festen Regeln (#112): aus der Rubrik (OpenStreetMap) und dem ersten
 * Satz des Wikipedia-Artikels. „Ruhig“, „romantisch“ und „lokal“ gibt es nur, wenn der Text es ausdrücklich sagt.
 */
final class SightTraits {

    private static final Pattern MUSEUM = word("\\p{L}*museum|\\p{L}*museen|\\p{L}*galerie|kunsthalle|art gallery|science cent(?:er|re)|planetarium");
    private static final Pattern OPEN_AIR = word("freilicht\\p{L}*|freiluft\\p{L}*|museumsdorf|open[- ]air");
    private static final Pattern AQUARIUM = word("\\p{L}*aquarium|ozeaneum|oceanarium|sea life");
    private static final Pattern ZOO = word("zoo|\\p{L}*tierpark|zoologische\\p{L}* garten|zoological garden|freizeitpark|vergnügungspark|themenpark|theme park|amusement park|wildpark");
    private static final Pattern VIEW = word("aussichtspunkt|aussichtsturm|aussichtsplattform|fernsehturm|fernseh- und \\p{L}*turm|viewpoint|lookout|"
            + "observation (?:deck|tower)|mirador|miradouro");
    private static final Pattern CASTLE = word("\\p{L}*schloss|\\p{L}*burg|burgruine|\\p{L}*palast|\\p{L}*palais|\\p{L}*festung|residenz|castle|palace|fortress");
    private static final Pattern STOP = word("\\p{L}*turm|\\p{L}*brücke|platz|\\p{L}*denkmal|statue|\\p{L}*brunnen|\\p{L}*tor|\\p{L}*kirche|\\p{L}*tempel|\\p{L}*schrein|kathedrale|dom|"
            + "tower|bridge|square|monument|fountain|gate|church|temple|shrine|cathedral");
    private static final Pattern QUIET = word("ruhige?[rnms]?|abgelegen\\p{L}*|abgeschieden\\p{L}*|quiet|secluded|tranquil");
    private static final Pattern ROMANTIC = Pattern.compile("\\b(?:romantische?[rnms]?|romantic)\\b(?!\\s+(?:stil|epoche|oper|musik|maler|dicht|style|era|period))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern LOCAL = word("(?:bei|unter|von) (?:den )?einheimischen|(?:with|among|by) locals");

    private SightTraits() {
    }

    /** Merkmale in fester Reihenfolge, siehe {@link SightProfiles#TRAITS}. */
    static List<String> of(String category, String text) {
        String kind = Sentences.of(text).stream().findFirst().orElse("");
        boolean aquarium = category.equals("Aquarium") || AQUARIUM.matcher(kind).find();
        boolean inside = aquarium || List.of("Museum", "Galerie", "Theater").contains(category)
                || category.isBlank() && MUSEUM.matcher(kind).find();
        List<String> traits = new ArrayList<>();
        if (ROMANTIC.matcher(text).find()) {
            traits.add("romantisch");
        }
        if (inside && !OPEN_AIR.matcher(text).find()) {
            traits.add("regentag");
        }
        if (QUIET.matcher(text).find()) {
            traits.add("ruhig");
        }
        if (LOCAL.matcher(text).find()) {
            traits.add("lokal");
        }
        if (aquarium || List.of("Zoo", "Freizeitpark").contains(category) || ZOO.matcher(kind).find()) {
            traits.add("familie");
        }
        if (category.equals("Aussichtspunkt") || VIEW.matcher(kind).find()) {
            traits.add("aussicht");
        }
        return traits;
    }

    /** Übliche Dauer aus {@link SightProfiles#DURATIONS} oder {@code null}, wenn Rubrik und Text nichts hergeben. */
    static String duration(String category, String text) {
        String kind = Sentences.of(text).stream().findFirst().orElse("");
        return switch (category) {
            case "Museum", "Galerie", "Aquarium", "Theater", "Park, Garten" -> "1–3 h";
            case "Aussichtspunkt", "Tempel, Kirche, Schrein" -> "unter 1 h";
            case "Zoo", "Freizeitpark", "Strand" -> "halber Tag";
            default -> {
                if (ZOO.matcher(kind).find()) {
                    yield "halber Tag";
                }
                if (CASTLE.matcher(kind).find() || MUSEUM.matcher(kind).find() || AQUARIUM.matcher(kind).find()) {
                    yield "1–3 h";
                }
                yield STOP.matcher(kind).find() ? "unter 1 h" : null;
            }
        };
    }

    private static Pattern word(String options) {
        return Pattern.compile("(?<!\\p{L})(?:" + options + ")(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
