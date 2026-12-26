package com.dmnkels.vacationplanner.integrations.menus;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Küchenwörterbuch (#111): Es gibt dem Sprachmodell die deutschen Wörter vor und prüft danach, ob sie in der Übersetzung
 * stehen und nichts dazugekommen ist – „Carbonara“ darf kein Kartoffelauflauf werden, und Fleisch darf nicht fehlen.
 */
final class DishWords {

    /**
     * Ein Begriff. {@code ingredient}: Zutat oder Gericht, nicht Eigenschaft oder Gefäß; {@code section}: Rubrik eines
     * Gerichts, das so heißt, sonst {@code null}.
     */
    record Word(String german, Pattern check, boolean ingredient, String section) {

        /** Ohne Erklärung in Klammern. */
        String brief() {
            return DishWords.brief(german);
        }

        /** Ohne Erklärung in Klammern, mit großem Anfang. */
        String title() {
            return capital(brief());
        }

        boolean noun() {
            return NOUN.matcher(brief()).matches();
        }

        /** „Cheeseburger“, „Kartoffelgratin“: ein fertiges Gericht. */
        boolean dish() {
            return noun() && section != null && !section.equals(SECTIONS.get("G")) && !GENERAL.matcher(brief()).matches();
        }

        boolean in(String text) {
            return check.matcher(text).find();
        }
    }

    /** Bekannte Wörter eines Namens in ihrer Reihenfolge und die Reste, die das Wörterbuch nicht kennt. */
    record Found(Map<String, Word> known, List<String> unknown) {
    }

    /** {@code OPEN}: Alles Bekannte stimmt, aber ein unbekanntes Wort wurde übersetzt. */
    enum Verdict { RIGHT, OPEN, WRONG }

    private static final int MAX_LISTED = 8;
    private static final int MAX_EXPLAINED = 4;
    /** Karaage ist frittiertes Hähnchen – außer es steht dabei, was frittiert ist. */
    private static final String KARAAGE = "frittiertes Hähnchen";
    private static final Map<String, String> SECTIONS = Map.of("V", "Vorspeise", "H", "Hauptgericht", "B", "Beilage", "D", "Dessert", "G", "Getraenk");
    /** „gegrillt“ und „in Butter gebraten“ sind Eigenschaften, „roher Schinken“ ist eine Zutat. */
    private static final Pattern NOUN = Pattern.compile("^(?!(?:in|im|aus|am|auf|nach|über|von|vom|zum|mit|ohne|des) ).*\\p{Lu}.*");
    private static final Pattern ASIAN = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]");
    private static final Pattern HIRAGANA = Pattern.compile("\\p{IsHiragana}+");
    /** Ein Hiragana-Zeichen daneben, das kein Bindewort ist: Das Wort ist nur ein Teil eines anderen. */
    private static final Pattern INSIDE = Pattern.compile("[\\p{IsHiragana}&&[^のとやはもお]]$");
    private static final Pattern INSIDE_NEXT = Pattern.compile("^[\\p{IsHiragana}&&[^のとやをがはもにで]]");
    /** Ein, zwei übrige Katakana neben einem kurzen Wort: „スイカ“ (Wassermelone) enthält „イカ“ (Tintenfisch). */
    private static final Pattern KATAKANA = Pattern.compile("[\\p{IsKatakana}ー]{1,3}");
    private static final Pattern CUT_OFF = Pattern.compile("(?<![\\p{IsKatakana}ー])[\\p{IsKatakana}ー]{1,2}$");
    private static final Pattern CUT_OFF_NEXT = Pattern.compile("^[\\p{IsKatakana}ー]{1,2}(?![\\p{IsKatakana}ー])");
    /** Zahlen und Trennzeichen: „天丼 えび1、きす1“ zählt auf, das letzte Wort ist nicht das wichtigste. */
    private static final Pattern LISTED = Pattern.compile("[\\s\\d、，,・/／+＋&＆]");
    /** Lässt sich beugen: „schwarze Bohnen“, „weißer Reis“, „Soße aus schwarzen Bohnen“, „Pommes frites“. */
    private static final Pattern PHRASE = Pattern.compile("((?:\\p{Ll}+e[rs]? )*)(\\p{Lu}[\\p{L}-]+)((?: frites| (?:aus|nach|in|von|vom) .+)?)");
    private static final Pattern ADJECTIVE = Pattern.compile("e([rs]?) ");
    /** „mit Pilzen“, „mit Hähnchenflügeln“. */
    private static final Pattern PLURAL = Pattern.compile("(?iu)(?:(?<=pilz|nüss|rücht|spieß|füß|kern|gewürz|klöß|keks)e|(?<=flügel|blätter|kräuter|eier))$");
    /** Mehrzahl oder weiblich: „mit schwarzen Bohnen“, „mit scharfer Soße“. */
    private static final Pattern MANY = Pattern.compile("(?iu)(?:n|(?<!anana|kürbi)s|(?<!salam)i|(?<=pilz|nüss|rücht|spieß|füß|kern|gewürz|klöß|keks)e|flügel|blätter|kräuter|eier)$");
    /** „Sashimi aus Thunfisch“, aber „Suppe mit Walfleisch“. */
    private static final Pattern MADE_OF = Pattern.compile("(?i).*(?:sashimi|speck|steak|schnitzel|tatar|carpaccio|ceviche|tataki|bällchen)");
    /** Steht im Japanischen hinten, ist aber nicht das Gericht: „かきバター“ sind Austern mit Butter. */
    private static final Pattern ADDED = Pattern.compile("(?i).*(?:soße|dressing|butter|creme|mayonnaise|ketchup|senf|essig)");
    /** „Penne Arrabbiata“, „Lambrusco Rosé“ – hier bleibt die Reihenfolge. */
    private static final Pattern STYLE = Pattern.compile("Arrabbiata|Bolognese|Carbonara|Amatriciana|Margherita|Rosé");
    /** „Galinha com cogumelos e algas“, „Tonnarelli co’i carciofi“: links das Gericht, rechts die Zutaten. */
    private static final Pattern WITH = Pattern.compile("(?iU) (?:com|con|with|avec|met|w/|coi|col|cogli|co ?['’´`]) ?(?:(?:las?|los|el|les?|os?|as?|il?|the|una?|uma?|r) )?(?<=[ '’´`])");
    private static final Pattern IN = Pattern.compile("(?iU) (?:in|en|em) (?:(?:la|el|una|um|uma|de|een|a) )?");
    private static final Pattern ITALIAN_WITH = Pattern.compile("(?iU) (?:aux?|al|ai|agli|alle|à|a la|a las|a l['’]) ?");
    private static final Pattern SAUCE = Pattern.compile("(?i).*soße\\b.*", Pattern.UNICODE_CHARACTER_CLASS);
    /** „Pizza tonno“, „Enchiladas de verduras“, „Camarão chop suey“: ein Grundgericht und was darin ist. */
    private static final Pattern FILLED = Pattern.compile("(?iu)(?:.* )?(?:pizza|pasta|spaghetti|penne|tagliatelle|fettuccine|linguine|rigatoni|tonnarelli|bucatini|pappardelle|ravioli|tortellini|cannelloni|lasagne|risotto|gnocchi|(?:reis)?nudeln|"
            + "reis|paella|couscous|curry|kroketten|enchiladas?|fajitas?|tacos?|burritos?|quesadillas?|nachos|burger|sandwich|wrap|toast|omelett|crêpes?|quiche|teigtaschen|frühlingsrollen?|chop suey|ramen|udon|soba|tempura|gratin|brötchen|"
            + "tatar|carpaccio|ceviche|tataki|hackbällchen|spieße|bao|rührei|salat|suppe|eintopf|auflauf|moqueca|empanadas?)");
    private static final Pattern FILLING = Pattern.compile("(?iu).*(?:hähnchen|huhn|ente|pute|rind|kalb|schwein|lamm|schinken|speck|wurst|salami|chorizo|fleisch|fisch|lachs|kabeljau|sardellen|sardinen|garnelen|krabben|krebs|hummer|muscheln|austern|oktopus|meeresfrüchte|"
            + "käse|mozzarella|feta|ricotta|parmesan|gorgonzola|gemüse|spinat|pilze|trüffel|tomaten?|paprika|zwiebeln?|auberginen?|zucchini|spargel|artischocken|avocado|tofu|bohnen|linsen|kichererbsen|kartoffeln|kürbis|brokkoli|lauch|pesto|knoblauch|champignons|algen|mais|bauch|brust|keule)");
    /** Daran hängt für manche die Gesundheit: Es darf nur dastehen, wenn die Karte es sagt. „(veg)“ heißt nicht „vegan“. */
    private static final Pattern CLAIM = Pattern.compile("vegan|vegetar|gluten|laktose|lactose|halal|koscher");
    /** „Kalt Udon“, „Frittierte Oktopus“: Am Anfang eines Namens steht der erste Fall, die Endung folgt dem Hauptwort. */
    private static final Pattern LEADING = Pattern.compile("^(Gegrillt|Gebraten|Frittiert|Gedämpft|Geschmort|Gekocht|Geröstet|Gebacken|Mariniert|Geräuchert|Gefüllt|Gemischt|Überbacken|Paniert|Karamellisiert|Hausgemacht|"
            + "Kalt|Warm|Heiß|Frisch|Klein|Groß|Scharf|Pikant|Rot|Weiß|Grün|Schwarz|Roh|Gereift|Saftig|Knusprig|Vegan|Vegetarisch|Traditionell|Natürlich)(e[rs]?)? (?=(\\p{Lu}[\\p{L}-]+)(?![\\p{L}-]| \\p{Lu}))");
    private static final Pattern MASCULINE = Pattern.compile("(?iu).*(?:oktopus|fisch|lachs|kabeljau|hecht|teufel|butt|barsch|aal|hummer|krebs|käse|reis|brei|mais|tofu|schinken|speck|bauch|nacken|braten|salat|spargel|spinat|kuchen|eintopf|"
            + "auflauf|burger|tee|kaffee|wein|saft|rum|likör|joghurt|pudding)");
    private static final Pattern NEUTER = Pattern.compile("(?iu).*(?:curry|gemüse|hähnchen|brötchen|fleisch|omelett|sandwich|brot|eis|steak|kotelett|filet|tatar|carpaccio|risotto|set|gericht|bier|wasser|rind|lamm|schwein|ei|ragout|püree)");
    /** „Rührei von süßer Blutwurst“ */
    private static final Pattern MADE_FROM = Pattern.compile("(?iU)^(\\w*(?:rührei|omelett|salat|suppe|eintopf|risotto|curry)) von (.+)$");
    /** „Veganische“, „süßsauerer“, „Geschmorene“, „Frittiene“, „Rotter Curry“, „vom Grill Hähnchenbrust“ */
    private static final Map<Pattern, String> MISTAKES = Map.of(
            Pattern.compile("(?iu)(?<=vegan)isch"), "",
            Pattern.compile("(?iu)(?<=süßsau)e(?=re)"), "",
            Pattern.compile("(?iu)(?<=eschmor)e?n(?=e)"), "t",
            Pattern.compile("(?iu)(?<=frittie)n(?=e)"), "rt",
            Pattern.compile("(?iU)(?<=\\brot)t(?=e[rs]? )"), "",
            Pattern.compile("(?U)\\b[Vv]om Grill (\\p{Lu}[\\p{L}-]+)"), "$1 vom Grill",
            Pattern.compile("^Spezial ((?:\\p{Ll}+ )+\\p{Lu}[\\p{L}-]+)$"), "$1 spezial",
            Pattern.compile(" (?=,)"), "");
    /** Heißt auf der Karte so, sagt aber nichts darüber, was auf dem Teller liegt. */
    private static final Pattern GENERAL = Pattern.compile("(?iu)(?:zutat|set|[\\p{L}-]*menü|tages\\p{L}+|fang des tages|auswahl .*|(?:kleine )?beilagen?|vorspeise|dessert|kleinigkeiten .*|extra-belag|tapas|gedeck)");
    /** Allein sagen auch sie nichts darüber, was es gibt. */
    private static final Pattern VAGUE = Pattern.compile("(?iu)(?:getränk\\p{L}*|kleinigkeiten.*|essen ohne .*|getränke ohne .*|[\\p{L}-]*menü|set|portion|platte)");
    private static final Pattern AND = Pattern.compile("(?iU) ?, ?(?:(?:e|y|and|et|en) )?| (?:e|y|and|et|en|&|\\+) ");
    /** „Gelato al limone“ ist Zitroneneis, kein Eis mit Zitrone. */
    private static final Pattern FLAVOURED = Pattern.compile("(?i).*(?:eis|sorbet|kuchen|torte|mousse|joghurt|creme|pudding|tee|saft|likör|soße|suppe)");
    /** Bindewörter der Karte vor einem großgeschriebenen Wort. */
    private static final Pattern FOREIGN_LINK = Pattern.compile("(?U)(?<!\\p{L})(?:de|del|de la|de las|de los|di|della|do|dos|con|com|with|avec|met|y|e|and|of|al|el|los|las)\\s+(\\p{Lu}\\p{L}{2,})");
    /** Ein Vokal am Ende, auch „-ia/-io/-ie“ nach einem Konsonanten und „-ee“. */
    private static final Pattern ENDING = Pattern.compile("(?<=.{4})(?:(?<![aeiou])i[aeo]|ee|[aeiou])$");
    /** Gehört ohne Komma hinter das Gericht: „Lachs aus Norwegen“, „Fisch des Tages“. */
    private static final Pattern CLOSE = Pattern.compile("^(?:aus|des) .*");
    private static final Pattern PREPOSITION = Pattern.compile("^(?:mit|in|im|aus|auf|nach|über|von|vom|am|zum|ohne|des) .*");
    private static final Pattern WITHOUT = Pattern.compile("(?<= )(?:sin|sem|senza|sans|without|zonder) \\S+|[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]{1,8}(?:抜き|なし|無し)");
    private static final Set<String> SMALL_WORDS = Set.copyOf(List.of(("de del la el los las lo con y e en al a o u un una uno para por l d da do das dos com na no nas nos ao aos di della dello dei degli delle "
            + "al alla alle allo ai agli co coi col con il gli le i in nel nella su per tra the and with of on or from served les du des au aux et ou avec sur sous sauf ses son sa par "
            + "met en van het een op of uit bij te sin sem senza sans without zonder cl ml gr kg uds ud pz pcs unidades st stuks estilo stile style nuestro nuestra nostro nostra notre onze our nosso nossa nossos nossas mesmo unid pecas os as um uma pelo pela em for ed ltr").split(" ")));
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}&&[^\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]]+");
    /** Bindewörter und Zählwörter japanischer Namen: „3種の…“, „各“ (je). */
    private static final Pattern ASIAN_GAPS = Pattern.compile("[一二三四五六七八九十]+(?=種|点|品|個|本|枚|貫|色|人|合|勺)|[分年日名様点品色ヶケ杯皿合勺全約他用入付各風味産県種個本枚貫]|"
            + "[\\s|・&のとをにでがはも、。「」!?~〜+\\p{Punct}\\p{InGeneralPunctuation}\\p{So}\\p{Sm}【】《》〈〉-]+");
    /** „くるくる巻いてお召し上がりください。“: ein Hinweis, kein Gericht. */
    private static final Pattern SENTENCE = Pattern.compile("(?:ください|下さい|ます|です|せん|した)か?(?:[。！!？?♪]|$)");
    /** Herkunft auf japanischen Weinkarten: „シャブリ[フランス]“. */
    private static final Pattern ORIGIN = Pattern.compile("\\[[^\\]]*(?:]|$)");
    private static final Pattern HAN = Pattern.compile("\\p{IsHan}");
    /** „El dorado“, „La llorona“: ein Name, den sich das Lokal ausgedacht hat. */
    private static final Pattern OWN_NAME = Pattern.compile("(?:el|la|lo|le|il|the) \\S+");
    /** „グリ－ン“: ein Minuszeichen statt des Längungsstrichs. */
    private static final Pattern DASH = Pattern.compile("(?<=\\p{IsKatakana})[-−‐](?=\\p{IsKatakana})");
    private static final Pattern BRACKETS = Pattern.compile("[(（][^)）]*[)）]");

    /** Japanisch: als Teil des Textes gesucht. Lange Ausdrücke zuerst: „タラコ“ vor „タコ“. */
    private final Map<String, Word> asian = new TreeMap<>(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
    /** Lateinische Schrift: ganze Wörter, genau so oder mit anderer Endung („fritto“, „fritte“, „fritti“). */
    private final Map<String, Word> latin = new HashMap<>();
    private final Map<String, Word> stems = new HashMap<>();
    private final List<Word> ingredients;
    /** Japanische Wörter, die selbst „ohne …“ heißen. */
    private final List<String> lacking;
    private int longest = 1;

    DishWords() {
        try (InputStream in = DishWords.class.getResourceAsStream("/menus/dish-words.csv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] cells = line.split(";", 4);
                String more = cells.length > 3 ? cells[3] : "";
                String section = SECTIONS.get(more.replace("-", ""));
                for (String w : cells[2].split(",")) {
                    if (more.endsWith("O")) { // „青森県産“: aus Aomori
                        Word from = new Word("aus " + cells[0], Pattern.compile(cells[1]), false, null);
                        add(w + "産", from);
                        add(w + "県産", from);
                    }
                    // „=“: heißt auf Deutsch genauso
                    add(w, cells[0].equals("=") ? new Word(capital(w), Pattern.compile(w.length() > 4 ? Pattern.quote(w) : "(?<!\\p{L})" + w + "(?!\\p{L})"), !more.startsWith("-"), section)
                            : new Word(cells[0], Pattern.compile(cells[1]), !more.startsWith("-") && NOUN.matcher(brief(cells[0])).matches(), section));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Küchenwörterbuch fehlt", e);
        }
        lacking = asian.keySet().stream().filter(w -> asian.get(w).german().startsWith("ohne ")).toList();
        ingredients = Stream.concat(latin.values().stream(), asian.values().stream()).filter(Word::ingredient).distinct().toList();
    }

    private void add(String words, Word word) {
        if (ASIAN.matcher(words).find()) {
            asian.put(words, word);
            return;
        }
        String key = plain(words);
        latin.put(key, word);
        longest = Math.max(longest, key.split(" ").length);
        // zwei Begriffe mit demselben Stamm („pesce“ Fisch, „pesche“ Pfirsiche): dann zählt nur das genaue Wort
        stems.merge(stem(key), word, (a, b) -> a != null && a.german().equals(b.german()) ? a : AMBIGUOUS);
    }

    private static final Word AMBIGUOUS = new Word("", Pattern.compile("$^"), false, null);

    Found find(String name) {
        String text = plain(BRACKETS.matcher(name).replaceAll(" "));
        if (ASIAN.matcher(text).find()) {
            text = ORIGIN.matcher(text).replaceAll(" ");
        }
        TreeMap<Integer, String> hits = new TreeMap<>();
        Map<String, Word> words = new HashMap<>();
        StringBuilder rest = new StringBuilder(text);
        if (ASIAN.matcher(text).find()) {
            asian.forEach((word, entry) -> {
                boolean tiny = word.length() < 3 && HIRAGANA.matcher(word).matches();
                for (int at = rest.indexOf(word); at >= 0; at = rest.indexOf(word, at + 1)) {
                    if (tiny && (INSIDE.matcher(rest.substring(0, at)).find() || INSIDE_NEXT.matcher(rest.substring(at + word.length())).find())) {
                        continue; // „なめらかに“ enthält „かに“, aber keine Krabbe
                    }
                    hits.put(at, word);
                    words.put(word, entry);
                    rest.replace(at, at + word.length(), "|".repeat(word.length()));
                }
            });
            for (int at : List.copyOf(hits.keySet())) {
                String word = hits.get(at);
                Map.Entry<Integer, String> before = hits.lowerEntry(at);
                if (words.get(word).german().equals(KARAAGE) && before != null && before.getKey() + before.getValue().length() == at && words.get(before.getValue()).ingredient()) {
                    words.put(word, look("frito")); // „タコ唐揚げ“: Oktopus frittiert, ohne Hähnchen
                }
                String next = rest.substring(at + word.length());
                // „天霧“ und „白州“ sind Namen: Ein einzelnes Zeichen vor einem unbekannten bedeutet dort etwas anderes
                boolean own = word.length() == 1 && HAN.matcher(word).matches() && HAN.matcher(next).lookingAt() && !ASIAN_GAPS.matcher(next).lookingAt();
                if (own || KATAKANA.matcher(word).matches() && (CUT_OFF.matcher(rest.substring(0, at)).find() || CUT_OFF_NEXT.matcher(next).find())) {
                    rest.replace(at, at + word.length(), word);
                    hits.remove(at);
                }
            }
        }
        List<MatchResult> tokens = TOKEN.matcher(rest.toString()).results().toList();
        boolean[] used = new boolean[tokens.size()];
        for (int size = Math.min(longest, tokens.size()); size > 0; size--) {
            for (int i = 0; i + size <= tokens.size(); i++) {
                String phrase = tokens.subList(i, i + size).stream().map(MatchResult::group).collect(Collectors.joining(" "));
                Word word = look(phrase);
                boolean free = word != null;
                for (int j = i; free && j < i + size; j++) {
                    free = !used[j];
                }
                if (free) {
                    hits.put(tokens.get(i).start(), phrase);
                    words.put(phrase, word);
                    Arrays.fill(used, i, i + size, true);
                }
            }
        }
        Map<String, Word> known = new LinkedHashMap<>();
        List<String> unknown = new ArrayList<>();
        hits.values().forEach(w -> {
            String german = words.get(w).german();
            if (german.equals("?")) {
                unknown.add(w); // „もも“: Hähnchenkeule oder Pfirsich
            } else if (!german.equals("~")) { // Füllwort
                known.put(w, words.get(w));
            }
        });
        for (int i = 0; i < used.length; i++) {
            String token = tokens.get(i).group();
            if (!used[i] && token.length() > 1 && !SMALL_WORDS.contains(token) && token.chars().noneMatch(Character::isDigit)) {
                unknown.add(token);
            }
        }
        for (String part : ASIAN_GAPS.matcher(TOKEN.matcher(rest).replaceAll(" ")).replaceAll(" ").trim().split(" ")) {
            if (part.length() > 1 || part.matches("\\p{IsHan}")) {
                unknown.add(part);
            }
        }
        return new Found(known, unknown);
    }

    private Word look(String phrase) {
        Word exact = latin.get(phrase);
        if (exact != null || SMALL_WORDS.contains(phrase)) {
            return exact;
        }
        Word similar = stems.get(stem(phrase));
        return similar == AMBIGUOUS ? null : similar;
    }

    /**
     * Ohne Endungs-s und Endung, solange vier Buchstaben bleiben: „fritos“, „fritas“ → „frit“, „formaggio“, „formaggi“ →
     * „formagg“, „grillé“, „grillées“ → „grill“. Der Ort „Pasaia“ wird dabei nicht zu „pasas“ (Rosinen).
     */
    private static String stem(String phrase) {
        return Arrays.stream(phrase.split(" "))
                .map(w -> ENDING.matcher(w.length() > 4 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w).replaceAll(""))
                .collect(Collectors.joining(" "));
    }

    static boolean ownName(String name) {
        return OWN_NAME.matcher(plain(name)).matches();
    }

    /**
     * Die Übersetzung aus dem Wörterbuch allein, ohne Sprachmodell: wenn der ganze Name ein einziger Begriff ist, wenn er
     * einem häufigen Bauplan folgt oder wenn es jedes Wort eines japanischen Namens kennt. Angaben in Klammern stehen
     * dahinter, soweit bekannt. Sonst {@code null}.
     */
    String translate(String name) {
        String whole = whole(name);
        String text = whole != null ? whole : ASIAN.matcher(name).find() ? compose(name) : phrase(name);
        return text == null ? null : explain(name, text) + details(name);
    }

    /**
     * „Galinha com cogumelos e algas“ → „Hähnchen mit Pilzen und Algen“, „Garnalen in kerrie saus“ → „Garnelen in Currysoße“,
     * „Pizza tonno e cipolla“ → „Pizza mit Thunfisch und Zwiebel“: nur, wenn jeder Teil bekannt ist und sich beugen lässt.
     */
    private String phrase(String name) {
        String text = outside(name).replaceAll("\\s+", " ");
        Found found = find(text);
        if (!found.unknown().isEmpty() || without(text)) {
            return null;
        }
        List<Word> words = List.copyOf(found.known().values());
        if (WITH.matcher(text).find()) {
            return linked(words, WITH.split(text, 2), " mit ", w -> true, w -> true);
        }
        String in = linked(words, IN.split(text, 2), " in ", w -> true, w -> SAUCE.matcher(w.brief()).matches());
        String al = in != null ? in : linked(words, ITALIAN_WITH.split(text, 2), " mit ", w -> !FLAVOURED.matcher(w.brief()).matches(), w -> true);
        return al != null ? al : filled(words, AND.matcher(text).find());
    }

    private String linked(List<Word> all, String[] sides, String link, Predicate<Word> left, Predicate<Word> right) {
        Word dish = sides.length < 2 ? null : single(sides[0]);
        List<Word> added = dish == null ? List.of() : Arrays.stream(AND.split(sides[1].strip())).map(this::single).toList();
        // „Pollo al ajillo“ ist eine Zubereitung: Dann kennt das Wörterbuch die Teile zusammen anders als einzeln
        if (dish == null || !dish.noun() || !left.test(dish) || added.contains(null) || !added.stream().allMatch(right)
                || !meanings(all).equals(meanings(Stream.concat(Stream.of(dish), added.stream()).toList()))) {
            return null;
        }
        if (added.size() == 1 && PREPOSITION.matcher(added.getFirst().brief()).matches()) {
            return capital(dish.brief() + " " + added.getFirst().brief());
        }
        List<String> foods = added.stream().map(DishWords::dative).distinct().toList();
        if (foods.size() == 1 && foods.getFirst() != null && dish.brief().endsWith(" Milch") && foods.getFirst().matches("(?iu).*milch")) {
            return capital(dish.brief().replaceAll("Milch$", foods.getFirst())); // „Espresso mit etwas pflanzlicher Milch“
        }
        return foods.contains(null) ? null : capital(dish.brief() + (dish.brief().contains(link) ? " und " : link) + join(foods));
    }

    /** „Gambas a la plancha“ → „Garnelen vom Grill“, „Enchiladas de verduras“ → „Enchiladas mit Gemüse“. */
    private static String filled(List<Word> words, boolean and) {
        if (words.size() < 2) {
            return null;
        }
        Word noun = words.stream().filter(Word::noun).findFirst().orElse(null);
        if (words.size() == 2 && noun != null) {
            Word other = words.get(noun == words.getFirst() ? 1 : 0);
            if (PREPOSITION.matcher(other.brief()).matches() || other.brief().equals("süßsauer")) {
                return capital(noun.brief() + " " + other.brief());
            }
        }
        Word head = words.stream().filter(w -> FILLED.matcher(w.brief()).matches()).findFirst().orElse(null);
        List<Word> foods = words.stream().filter(w -> w != head).toList();
        // „Pollo y arroz“ ist kein Reisgericht
        if (head == null || head != words.getFirst() && (and || words.size() > 2)
                || !foods.stream().allMatch(w -> FILLING.matcher(w.brief()).matches() && dative(w) != null)) {
            return null;
        }
        return capital(head.brief() + (MADE_OF.matcher(head.brief()).matches() ? " aus " : " mit ") + join(foods.stream().map(DishWords::dative).distinct().toList()));
    }

    private static Set<String> meanings(Collection<Word> words) {
        return words.stream().map(Word::german).collect(Collectors.toSet());
    }

    /** Der Begriff, wenn der Text genau einer ist; sonst {@code null}. */
    private Word single(String text) {
        Found found = find(text);
        return found.known().size() == 1 && found.unknown().isEmpty() && !without(text) ? found.known().values().iterator().next() : null;
    }

    /** „schwarze Bohnen“ → „schwarzen Bohnen“, „weißer Reis“ → „weißem Reis“; {@code null}, wenn der Begriff anders gebaut ist. */
    private static String dative(Word word) {
        Matcher phrase = PHRASE.matcher(word.brief());
        if (!phrase.matches()) {
            return null;
        }
        String noun = phrase.group(2);
        String ending = MANY.matcher(noun).find() ? "en " : "er ";
        return ADJECTIVE.matcher(phrase.group(1)).replaceAll(a -> a.group(1).isEmpty() ? ending : "em ") + PLURAL.matcher(noun).replaceAll("$0n") + phrase.group(3);
    }

    /**
     * „Traditionelles Prego“ hilft niemandem: Bei Gerichten, die auch auf Deutsch so heißen, gehört die Erklärung des
     * Wörterbuchs dahinter.
     */
    String explain(String name, String german) {
        String text = german;
        for (Word word : find(name).known().values()) {
            String meaning = word.german().replaceAll(".*\\(|\\).*", "").toLowerCase(Locale.ROOT);
            if (foreign(word) && !text.toLowerCase(Locale.ROOT).contains(meaning)) { // „Warmer Sencha, grüner Tee“
                text = Pattern.compile("(?iU)(?<!\\p{L})" + Pattern.quote(word.brief()) + "(?![\\p{L}-]| \\()").matcher(text)
                        .replaceFirst(Matcher.quoteReplacement(word.german()));
            }
        }
        return text;
    }

    /** „Prego (kleines Steak, …)“: vorn steht der fremde Name, in der Klammer die Erklärung – bei „Weißfisch (Kisu)“ umgekehrt. */
    private boolean foreign(Word word) {
        Word same = latin.get(plain(word.brief()));
        return !word.brief().equals(word.german()) && same != null && same.german().equals(word.german());
    }

    /**
     * Die Übersetzung, wenn der ganze Name ein einziger Begriff ist („Albóndigas“ → „Hackbällchen“), hier mit Erklärung:
     * „Picanha (Tafelspitz vom Grill)“; sonst {@code null}.
     */
    String whole(String name) {
        Found found = find(name);
        return found.known().size() == 1 && found.unknown().isEmpty() && (found.known().containsKey(plain(name)) || !without(name))
                ? capital(found.known().values().iterator().next().german()) : null;
    }

    /** „くじら汁“ → „Suppe mit Walfleisch“: Im Japanischen steht das wichtigste Wort am Ende. */
    private String compose(String name) {
        List<Word> parts = complete(name);
        if (parts.isEmpty() || parts.stream().noneMatch(Word::noun) || !ASIAN.matcher(outside(name)).find() || LISTED.matcher(outside(name)).find()) {
            return null;
        }
        if (parts.getLast().brief().startsWith("aus ")) { // „…～青森県産りんご使用“: Die Herkunft ist nicht das Gericht
            parts = Stream.concat(Stream.of(parts.getLast()), parts.stream().limit(parts.size() - 1L)).toList();
        }
        List<Word> before = parts.subList(0, parts.size() - 1);
        Word last = parts.getLast();
        List<Word> foods = before.stream().filter(Word::ingredient).toList();
        List<String> more = before.stream().filter(w -> !w.ingredient()).map(Word::brief).toList();
        if (!last.noun()) { // „あじの酢の物“: Stöcker, in Essig angemacht
            return foods.isEmpty() ? null : capital(listed(Stream.of(List.of(join(foods.stream().map(Word::brief).toList())), more, List.of(last.brief())).flatMap(List::stream).toList()));
        }
        if (!foods.stream().allMatch(w -> dative(w) != null)) {
            return capital(String.join(", ", Stream.concat(Stream.concat(Stream.of(last), foods.stream()).map(Word::brief), more.stream()).toList()));
        }
        if (ADDED.matcher(last.brief()).matches() && !foods.isEmpty() && dative(last) != null) {
            Word main = foods.getFirst();
            foods = Stream.concat(foods.stream().skip(1), Stream.of(last)).toList();
            last = main;
        } else if (STYLE.matcher(last.brief()).matches() && foods.size() == 1) {
            return capital(foods.getFirst().brief() + " " + last.brief() + (more.isEmpty() ? "" : ", " + String.join(", ", more)));
        }
        String link = MADE_OF.matcher(last.brief()).matches() ? " aus " : " mit ";
        String[] dish = last.brief().split(link, 2); // „Udon mit kräftiger Soße“ und noch etwas: „…, Garnelen und Tempura“
        String front = foods.isEmpty() ? last.brief() : dish[0] + link + join(Stream.concat(Arrays.stream(dish).skip(1), foods.stream().map(DishWords::dative)).toList());
        for (String word : more.stream().sorted(Comparator.comparing(w -> !CLOSE.matcher(w).matches())).toList()) {
            front += (CLOSE.matcher(word).matches() || foods.isEmpty() && PREPOSITION.matcher(word).matches() ? " " : ", ") + word; // „Soba in Brühe“
        }
        return capital(front);
    }

    /** „Mousse de chocolate“ → „Mousse, Schokolade“: alle Wörter hintereinander, wenn das Wörterbuch jedes kennt; sonst {@code null}. */
    String list(String name) {
        List<Word> parts = complete(name);
        List<Word> shown = new ArrayList<>(parts.size() <= MAX_LISTED ? parts : parts.stream().filter(Word::ingredient).limit(MAX_LISTED).toList());
        int food = shown.stream().map(Word::noun).toList().indexOf(true);
        if (food > 0) {
            shown.addFirst(shown.remove(food)); // „Gestoomde tarbot“: Steinbutt, gedämpft
        }
        return shown.isEmpty() ? null : capital(listed(shown.stream()
                .map(w -> shown.size() <= MAX_EXPLAINED && foreign(w) ? w.german() : w.brief()).toList())) + details(name);
    }

    /**
     * „どんじゃか鍋“ → „Eintopf u. a.“: was das Wörterbuch von einem japanischen Namen kennt, wenn ihm einzelne Wörter fehlen.
     * Ohne Zutat oder Gericht hilft das niemandem: {@code null}. Kurze Katakana, an denen etwas Unbekanntes hängt, zählen
     * nicht – „ブリオシーヌ“ ist keine Gelbschwanzmakrele.
     */
    String partial(String name) {
        if (!ASIAN.matcher(name).find() || without(name) || SENTENCE.matcher(name).find()) {
            return null;
        }
        Found found = find(name);
        String text = plain(outside(name));
        List<Word> parts = found.known().entrySet().stream().filter(e -> ASIAN.matcher(e.getKey()).find()).filter(e -> !KATAKANA.matcher(e.getKey()).matches()
                || found.unknown().stream().noneMatch(u -> text.contains(e.getKey() + u) || text.contains(u + e.getKey()))).map(Map.Entry::getValue).toList();
        List<String> foods = parts.stream().filter(w -> (w.ingredient() || w.dish()) && !VAGUE.matcher(w.brief()).matches()).map(Word::brief).distinct().limit(MAX_EXPLAINED).toList();
        List<String> more = parts.stream().filter(w -> !w.noun() && !w.ingredient()).map(Word::brief).distinct().limit(1).toList();
        // „唐揚げサンド Karaage Sando“: Was in lateinischer Schrift dasteht, liest man selbst
        boolean all = found.unknown().stream().noneMatch(u -> ASIAN.matcher(u).find());
        return foods.isEmpty() ? null : capital(listed(Stream.concat(foods.stream(), more.stream()).toList())) + (all ? "" : " u. a.");
    }

    /**
     * Die Wörter eines Namens in ihrer Reihenfolge, jedes nur einmal und ohne solche, die in einem anderen
     * stecken („Hähnchen“ neben „frittiertes Hähnchen“); leer, wenn eines unbekannt ist.
     */
    private List<Word> complete(String name) {
        Found found = find(name);
        if (!found.unknown().isEmpty() || without(name)) {
            return List.of();
        }
        Map<String, Word> parts = new LinkedHashMap<>();
        found.known().values().forEach(w -> parts.putIfAbsent(w.brief(), w));
        // „Hähnchen“ steckt in „frittiertes Hähnchen“, aber „Lachs“ nicht in „Lachsrogen“
        return parts.values().stream().filter(w -> parts.keySet().stream()
                .noneMatch(o -> o.length() > w.brief().length() && List.of(o.split("[ -]")).contains(w.brief()))).toList();
    }

    /** „グラスワイン（赤）“ → „ (rot)“; Unbekanntes in Klammern fehlt, das Original steht ohnehin daneben. */
    private String details(String name) {
        return BRACKETS.matcher(name).results().map(m -> m.group().substring(1, m.group().length() - 1)).filter(b -> !without(b)).map(this::find)
                .filter(f -> !f.known().isEmpty() && f.unknown().isEmpty())
                .map(f -> " (" + f.known().values().stream().map(Word::brief).distinct().collect(Collectors.joining(", ")) + ")").collect(Collectors.joining());
    }

    /** Ob das Wörterbuch alles kennt, was der Name in Klammern nennt. */
    boolean knowsDetails(String name) {
        return BRACKETS.matcher(name).results().map(m -> find(m.group().substring(1, m.group().length() - 1))).allMatch(f -> f.unknown().isEmpty());
    }

    private boolean without(String name) {
        String text = " " + plain(name);
        for (String own : lacking) {
            text = text.replace(own, " "); // „汁なし“ (ohne Brühe) steht selbst im Wörterbuch
        }
        return WITHOUT.matcher(text).find();
    }

    private static String outside(String name) {
        return BRACKETS.matcher(name).replaceAll(" ").strip();
    }

    /** „Filet, Rind vom Grill“: Angaben mit „vom“ oder „nach“ schließen sich ohne Komma an. */
    private static String listed(List<String> words) {
        return String.join(", ", words).replaceAll(", (?=(?:mit|in|im|aus|auf|nach|über|von|vom|am|zum|ohne) )", " ")
                .replaceFirst("((?:^|, )(?:\\p{Ll}+ )?\\p{Lu}[\\p{L}-]+), (?=des )", "$1 "); // „Fisch des Tages“
    }

    /** „Austern, Basilikum und Öl“ */
    private static String join(List<String> words) {
        return words.size() < 2 ? String.join("", words) : String.join(", ", words.subList(0, words.size() - 1)) + " und " + words.getLast();
    }

    private static String brief(String german) {
        return german.replaceAll("\\s*\\([^)]*\\)", "");
    }

    private static String capital(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /**
     * Rubrik eines Gerichts, das mit einem eindeutigen Wort anfängt („Ensalada de pollo“); im Japanischen steht das
     * wichtigste Wort am Ende („チキンのサラダ“). Sonst {@code null}.
     */
    String section(String name) {
        String text = plain(BRACKETS.matcher(name).replaceAll(" "));
        if (ASIAN.matcher(text).find()) {
            String core = text.replaceAll("\\s*\\d+\\p{Alnum}*\\s*", "").trim();
            return asian.entrySet().stream().filter(e -> core.endsWith(e.getKey())).findFirst().map(e -> e.getValue().section()).orElse(null);
        }
        String[] tokens = text.split(" ");
        for (int size = Math.min(longest, tokens.length); size > 0; size--) {
            Word word = look(String.join(" ", Arrays.copyOf(tokens, size)));
            if (word != null) {
                return word.section();
            }
        }
        return null;
    }

    /** Ob der Name nur Getränke nennt: „Café con leche“, aber nicht „Sake nigiri“ – Sake heißt auch der Lachs. */
    boolean drink(String name) {
        List<Word> foods = find(name).known().values().stream().filter(Word::ingredient).toList();
        return !foods.isEmpty() && foods.stream().allMatch(w -> SECTIONS.get("G").equals(w.section())) && !plain(name).startsWith("sake");
    }

    Verdict check(String name, String german) {
        Found found = find(name);
        String text = german.toLowerCase(Locale.ROOT);
        String kept = plain(german);
        if (text.isBlank() || without(name) && !text.matches(".*(ohne|frei|still).*") || halfTranslated(name, german)) {
            return Verdict.WRONG;
        }
        String rest = text;
        for (Word word : found.known().values()) {
            if (!word.in(text) && !word.in(kept)) {
                return Verdict.WRONG;
            }
            for (String own : word.german().toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) {
                rest = own.length() > 3 ? rest.replace(own, " ") : rest; // „Runzelkartoffeln“ sind keine zusätzlichen Kartoffeln
            }
            rest = word.check().matcher(rest).replaceAll(" ");
        }
        for (Word word : find(name.replaceAll("[()（）]", " ")).known().values()) {
            rest = word.check().matcher(rest).replaceAll(" "); // „Ensalada (con pollo)“: Hähnchen ist nicht erfunden
        }
        if (CLAIM.matcher(rest).find()) {
            return Verdict.WRONG;
        }
        if (found.unknown().stream().anyMatch(u -> !kept.contains(u))) {
            return Verdict.OPEN;
        }
        for (String own : found.unknown()) {
            rest = rest.replace(own, " ");
        }
        String added = rest;
        return ingredients.stream().anyMatch(w -> w.in(added)) ? Verdict.WRONG : Verdict.RIGHT;
    }

    /** „Ladrón de Apfel“: Hinter einem fremden Bindewort steht ein deutsches Wort, das nicht auf der Karte steht. */
    private static boolean halfTranslated(String name, String german) {
        String own = " " + plain(name) + " ";
        return FOREIGN_LINK.matcher(german).results().map(m -> plain(m.group(1))).anyMatch(w -> !own.contains(" " + w + " "));
    }

    /** Ob zwei Namen dieselben bekannten Zutaten und Eigenschaften haben. */
    boolean sameWords(String name, String other) {
        return meanings(find(name).known().values()).equals(meanings(find(other).known().values()));
    }

    /** Fehler, die das Modell immer wieder macht: falsche Wortformen und Endungen wie „Frittierte Oktopus“. */
    String corrected(String german) {
        String text = german.strip();
        for (Map.Entry<Pattern, String> mistake : MISTAKES.entrySet()) {
            text = mistake.getKey().matcher(text).replaceAll(mistake.getValue());
        }
        Matcher from = MADE_FROM.matcher(text);
        if (from.matches() && german(from.group(2))) {
            text = from.group(1) + " mit " + from.group(2);
        }
        return text.isEmpty() ? text : LEADING.matcher(capital(text)).replaceFirst(m -> m.group(1) + ending(m.group(3), m.group(2)) + " ");
    }

    private static String ending(String noun, String given) {
        if (MASCULINE.matcher(noun).matches()) {
            return "er";
        }
        // „Veganer Fajita“: Was auf „-a“ oder „-e“ endet, ist weiblich oder Mehrzahl
        return NEUTER.matcher(noun).matches() ? "es" : given == null || noun.matches("(?iu).*[ae]") ? "e" : given;
    }

    /** Ob ein deutsches Küchenwort vorkommt; „Moyashi-itame“ ist nur eine Umschrift und hilft niemandem. */
    boolean german(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return ingredients.stream().anyMatch(w -> w.in(lower));
    }

    /** Ob ein bekanntes Wort auf Deutsch anders heißt oder eine Zutat ist; „Viña Mayor Reserva“ ist nur ein Name. */
    boolean translatable(String name) {
        return find(name).known().entrySet().stream().anyMatch(e -> e.getValue().ingredient() || !plain(e.getValue().german()).equals(e.getKey()));
    }

    /** Ob der Text ein Gericht oder eine Zutat nennt, nicht nur Eigenschaften. */
    boolean food(String text) {
        return find(text).known().values().stream().anyMatch(Word::noun);
    }

    /** Ob zwei Fassungen eines Namens dasselbe Gericht meinen können: Sie haben eine Zutat gemeinsam. */
    boolean related(String name, String other) {
        List<Word> left = find(name).known().values().stream().filter(Word::noun).toList();
        List<Word> right = find(other).known().values().stream().filter(Word::noun).toList();
        return left.isEmpty() || left.stream().anyMatch(a -> right.stream().anyMatch(b -> a.in(b.german().toLowerCase(Locale.ROOT)) || b.in(a.german().toLowerCase(Locale.ROOT))));
    }

    /** Zutaten einer längeren Beschreibung, soweit das Wörterbuch sie kennt; „sin ajo“ zählt nicht. */
    List<String> ingredients(String description) {
        String text = WITHOUT.matcher(" " + plain(description)).replaceAll(" ");
        // „te gusta“ ist kein Tee: Kurze Wörter sind in Sätzen zu oft etwas anderes
        return find(text).known().entrySet().stream().filter(e -> (e.getValue().ingredient() || e.getValue().dish()) && (e.getKey().length() > 2 || ASIAN.matcher(e.getKey()).find()))
                .map(e -> e.getValue().title()).distinct().toList();
    }

    /** Kleinbuchstaben ohne Akzente; bei japanischer Schrift bleiben Zeichen und Trennstellen, wie sie sind. */
    static String plain(String text) {
        String t = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        if (ASIAN.matcher(t).find()) {
            return DASH.matcher(t).replaceAll("ー").trim();
        }
        return Normalizer.normalize(t.replace("œ", "oe").replace("æ", "ae"), Normalizer.Form.NFKD).replaceAll("\\p{M}+", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
