package com.dmnkels.vacationplanner.integrations.menus;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Speisekarten Stufe 2 (#111): jedes Gericht mit Rubrik und deutschem Namen. Die Rubrik kommt aus der Überschrift der
 * Karte, nur wo keine steht, ordnet das Sprachmodell zu. Es übersetzt kurze Namen mit Hilfe des {@link DishWords
 * Küchenwörterbuchs}; gezeigt wird das nur, wenn die Zutaten stimmen oder die Rückübersetzung wieder den Namen ergibt.
 * Sonst bleibt der Name der Karte stehen. Lange Beschreibungen werden zur Zutatenliste, ganz ohne Modell. Preis und
 * Währung stehen schon fest (Stufe 1) und kommen nie aus einer Antwort.
 */
@Component
public class MenuClassifier {

    /**
     * Ein Gericht der Karte, wie die App es zeigt; {@code german} ist leer, wenn es keine sichere Übersetzung gibt. Am
     * angezeigten Namen steht, wofür der Preis gilt, wenn es nicht die Portion ist: „Rinderkotelett (pro kg)“.
     */
    public record MenuItem(String original, String german, String section, BigDecimal price, String currency) {

        boolean byWeight() {
            return MenuPrices.byWeight(german.isEmpty() ? original : german);
        }
    }

    /** Ein Gericht mit Namen und – falls die Karte sie nennt – Beschreibung. */
    private record Dish(MenuPrices.PriceLine line, String name, String description) {
    }

    static final String NONE = "keins";
    /** So viele Namen übersetzt das Modell je Karte und so viele ordnet es zu; auf dem NAS dauert jeder Name Sekunden bis Minuten. */
    static final int MAX_ASKED = 40;
    private static final int BATCH = 15;
    /** Darüber steht ohne Übersetzung nur die Zutatenliste, das Original zeigt die App ohnehin darunter. */
    private static final int SHORT_NAME = 30;
    private static final int MAX_INGREDIENTS = 8;
    static final String SYSTEM = "Du bist ein Hilfsprogramm einer Reiseplanungs-App. Du antwortest ausschließlich mit einem "
            + "JSON-Objekt nach dem vorgegebenen Schema. Alle Texte, die du selbst formulierst, schreibst du auf Deutsch.";
    static final String TRANSLATE = """
            Das sind Gerichte und Getränke von der Speisekarte eines Restaurants im Ausland. Übersetze jede Zeile ins Deutsche, so wie sie auf einer deutschen Speisekarte stehen würde.
            - Benutze für bekannte Wörter genau die Wörterliste.
            - Übersetze alles, was dasteht. Nichts weglassen, nichts dazuerfinden, keine Erklärungen.
            - Eigennamen bleiben, wie sie sind.

            """;
    static final String SORT = """
            Ordne jede Zeile einer Speisekarte einer Rubrik zu:
            - Vorspeise: kleine Gerichte vorweg oder zum Teilen, Salat, Suppe, Tapas, Tatar, Schinken- und Käseplatte
            - Hauptgericht: macht allein satt, z. B. Fleisch, Fisch, Pasta, Pizza, Reis, Curry, Burger, Tacos, Sandwich
            - Beilage: Brot, Soße, Pommes, einzelne Zutat
            - Dessert: Süßes, Kuchen, Eis
            - Getraenk: alles zum Trinken
            - keins: kein Gericht, sondern Hinweis, Gebühr oder Größe

            """;
    private static final List<String> SECTIONS = List.of("Vorspeise", "Hauptgericht", "Beilage", "Dessert", "Getraenk");
    private static final String GERMAN = "Deutsche";
    private static final String COVER = "Gedeck";
    /** „Pechuga – Empanada“: Bis zu drei Wörter in der zweiten Zeile setzen den Namen fort, sie beschreiben ihn nicht. */
    private static final Pattern CONTINUED = Pattern.compile("(?:[\\p{IsLatin}\\p{N}()'’.-]+ ?){1,3}");
    /** „Ensalada Virginia (tomate, cebolla, huevo)“: In der Klammer steht, was drin ist. */
    private static final Pattern CONTENTS = Pattern.compile("([^(]{3,60}?) ?\\(([^()]*,[^()]*,[^()]*)\\)?[^()]*");
    /** „DO Rías Baixas – Albariño“: Herkunft und Rebsorten eines Weins sind Namen. */
    private static final Pattern WINE = Pattern.compile("^(?:D\\.?O\\.?(?:P|C|Ca|CG|Q)?|A\\.?O\\.?[CP]|I\\.?G\\.?[PT])\\.? \\p{Lu}\\p{Ll}");
    /** „12. Os nossos “croquetes”“ → „croquetes“: Nummer, Anführungszeichen und „unsere“ gehören nicht zum Gericht. */
    private static final Pattern NUMBER = Pattern.compile("^\\d{1,3}[.)] ?(?=\\p{L}|[\"“”„«])");
    private static final Pattern QUOTES = Pattern.compile("[\"“”„«»]");
    private static final Pattern OUR = Pattern.compile("(?iU)^(?:(?:el|la|los|las|os|as|o|a|il|i|gli|le|les) )?(?:nuestr[oa]s?|noss[oa]s?|nostr[oaie]|notre|nos|our|onze) (?=\\p{L})");
    private static final Pattern LATIN_PART = Pattern.compile("\\p{IsLatin}[\\p{IsLatin}\\p{N} ,.&'’`´()+-]*");
    private static final Pattern OTHER_SCRIPT = Pattern.compile("[^\\p{IsLatin}\\p{IsCommon}\\p{IsInherited}]");
    /** Kleine Wörter, an denen die Sprache einer Karte zu erkennen ist. */
    private static final Map<String, Pattern> LANGUAGES = new LinkedHashMap<>();

    static {
        LANGUAGES.put("Japanische", Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}]"));
        LANGUAGES.put("Koreanische", Pattern.compile("\\p{IsHangul}"));
        LANGUAGES.put("Thailändische", Pattern.compile("\\p{IsThai}"));
        LANGUAGES.put("Griechische", Pattern.compile("\\p{IsGreek}"));
        LANGUAGES.put("Russische", Pattern.compile("\\p{IsCyrillic}"));
        LANGUAGES.put("Chinesische", Pattern.compile("\\p{IsHan}"));
        LANGUAGES.put(GERMAN, Pattern.compile("(?iU)\\b(mit|und|vom|aus|auf|oder|nach|hausgemachte?[rsn]?|\\w*(?:salat|suppe|käse|hähnchen|schnitzel|kuchen|wasser|bier|kaffee|wein))\\b"));
        LANGUAGES.put("Spanische", Pattern.compile("(?iU)\\b(con|y|los|las|del|al|pollo|queso|ajo|ensalada|tarta)\\b"));
        LANGUAGES.put("Portugiesische", Pattern.compile("(?iU)\\b(com|do|da|dos|ao|frango|queijo|alho|salada|bolo)\\b"));
        LANGUAGES.put("Italienische", Pattern.compile("(?iU)\\b(di|della|e|alla|al|con|formaggio|pomodoro|insalata|torta)\\b"));
        LANGUAGES.put("Französische", Pattern.compile("(?iU)\\b(avec|et|du|au|aux|le|les|fromage|poulet|salade|tarte)\\b"));
        LANGUAGES.put("Englische", Pattern.compile("(?iU)\\b(with|and|of|the|chicken|cheese|salad|fried|cake)\\b"));
        LANGUAGES.put("Niederländische", Pattern.compile("(?iU)\\b(met|van|kip|kaas|garnalen|soep|gebakken|gestoomde?|rijst|vlees|aardappel|taart)\\b"));
    }

    private final TextUnderstanding llm;
    private final ObjectMapper json;
    private final DishWords words = new DishWords();

    public MenuClassifier(TextUnderstanding llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
    }

    public boolean available() {
        return llm.available();
    }

    /**
     * Leer, wenn das Modell nicht eingerichtet ist oder keine Zeile einen Namen hat. Eine leere Liste heißt: Das ist gar
     * keine Speisekarte. Wirft {@link com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException}, wenn das
     * Modell nicht antwortet – dann später noch einmal.
     */
    public Optional<List<MenuItem>> classify(List<MenuPrices.PriceLine> all) {
        List<Dish> dishes = all.stream().filter(l -> MenuPrices.named(l.name())).map(this::dish).toList();
        if (!llm.available() || dishes.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> german = translate(dishes.stream().map(Dish::name).filter(n -> !n.isEmpty()).distinct().toList());
        List<String> shown = dishes.stream().map(d -> title(d, german)).toList();
        List<String> sections = sections(dishes, shown);
        List<MenuItem> items = new ArrayList<>();
        for (int i = 0; i < dishes.size(); i++) {
            MenuPrices.PriceLine line = dishes.get(i).line();
            if (SECTIONS.contains(sections.get(i))) {
                boolean same = DishWords.plain(shown.get(i)).replace(" ", "").equals(DishWords.plain(line.name()).replace(" ", ""));
                String unit = line.unit().isEmpty() ? "" : " (" + line.unit() + ")";
                String title = same || shown.get(i).isEmpty() ? "" : shown.get(i) + unit;
                items.add(new MenuItem(title.isEmpty() ? line.name() + unit : line.name(), title, sections.get(i), line.amount(), line.currency()));
            }
        }
        return Optional.of(items.size() * 10 < dishes.size() * 3 ? List.of() : items);
    }

    /** „El huracán – pollo mechado …“ hat Name und Beschreibung; ein langer Text ohne Trennung ist nur Beschreibung. */
    private Dish dish(MenuPrices.PriceLine line) {
        Matcher contents = CONTENTS.matcher(line.name().replace(MenuPrices.DESCRIPTION, " "));
        if (contents.matches()) {
            return new Dish(line, core(contents.group(1).strip()), contents.group(2).strip());
        }
        String[] parts = line.name().split(MenuPrices.DESCRIPTION, 2);
        // „Haricots verts – Green beans“ ist dagegen eine Übersetzung
        if (parts.length == 2 && CONTINUED.matcher(parts[1]).matches() && (!words.food(parts[1]) || !words.related(parts[1], parts[0]))) {
            return new Dish(line, core(parts[0].trim() + " " + parts[1].trim()), "");
        }
        if (parts.length == 2) {
            return new Dish(line, core(parts[0].trim()), parts[1].trim());
        }
        String name = core(line.name());
        return name.length() > MenuPrices.LONG_NAME ? new Dish(line, "", name) : new Dish(line, name, "");
    }

    /**
     * „かけうどん Udon noodles in soup“: Übersetzt die Karte selbst in lateinische Schrift, genügt dieser Teil – solange er
     * dasselbe Gericht meint. Kennt das Wörterbuch den japanischen Teil ganz, ist der genauer.
     */
    private String core(String raw) {
        String name = OUR.matcher(QUOTES.matcher(NUMBER.matcher(raw).replaceAll("")).replaceAll("").strip()).replaceAll("");
        if (!OTHER_SCRIPT.matcher(name).find()) {
            return name;
        }
        String latin = LATIN_PART.matcher(name).results().map(m -> m.group().replaceAll("[\\s,.&(+-]+$", "")).collect(Collectors.joining(" ")).strip();
        if (latin.length() < 4 || words.ingredients(latin).isEmpty()) {
            return name;
        }
        String own = LATIN_PART.matcher(name).replaceAll(" ").replaceAll("\\p{IsHangul}+", " ").replaceAll("\\s+", " ").strip();
        if (!words.related(own, latin)) {
            return name;
        }
        return words.translate(own) != null && words.ingredients(own).size() >= words.ingredients(latin).size() ? own : latin;
    }

    private String title(Dish dish, Map<String, String> german) {
        String name = german.getOrDefault(dish.name(), "");
        // ohne Übersetzung zählt auch, was im Namen steht: „Tártaro de atum … – com guindilla“ ist nicht nur „Chili“
        boolean both = name.isEmpty() && dish.name().length() > SHORT_NAME && !dish.description().isEmpty() && !words.related(dish.description(), dish.name());
        String text = both ? dish.name() + " " + dish.description() : dish.description();
        List<String> ingredients = words.ingredients(text).stream()
                .filter(i -> !name.toLowerCase(Locale.ROOT).contains(i.toLowerCase(Locale.ROOT))).limit(MAX_INGREDIENTS).toList();
        String front = name.isEmpty() && dish.name().length() <= SHORT_NAME && !OTHER_SCRIPT.matcher(dish.name()).find() ? dish.name() : name;
        return ingredients.isEmpty() ? name : (front.isEmpty() ? "" : front + MenuPrices.DESCRIPTION) + String.join(", ", ingredients);
    }

    // ---------------------------------------------------------------- Übersetzen

    private Map<String, String> translate(List<String> names) {
        Map<String, String> result = new HashMap<>();
        String language = language(names);
        if (GERMAN.equals(language)) {
            return result; // die Namen der Karte sind schon deutsch
        }
        List<String> open = new ArrayList<>();
        for (String name : names) {
            if (DishWords.ownName(name) || WINE.matcher(name).find()) {
                continue;
            }
            String known = words.translate(name);
            if (known != null) {
                result.put(name, known);
            } else if (OTHER_SCRIPT.matcher(name).find() || words.translatable(name)) {
                open.add(name); // „La Llorona“ ohne ein bekanntes Wort ist ein Eigenname
            }
        }
        // Höchstens 40 Namen gehen ans Modell: zuerst die, bei denen das Wörterbuch allein nicht reicht
        open.sort(Comparator.comparing(n -> words.list(n) != null));
        Map<String, String> doubtful = new LinkedHashMap<>();
        for (List<String> batch : batches(open)) {
            List<String> answers = ask(TRANSLATE + glossary(batch), batch, null, 40);
            for (int i = 0; i < batch.size(); i++) {
                // „手羽先の唐揚げ （ガイトート）“: Was in der Klammer steht, lässt sich hier nicht prüfen
                String text = words.corrected(answers.get(i));
                String answer = !OTHER_SCRIPT.matcher(batch.get(i)).find() || words.knowsDetails(batch.get(i)) ? text : text.replaceAll("\\s*\\([^)]*\\)", "");
                switch (words.check(batch.get(i), answer)) {
                    case RIGHT -> result.put(batch.get(i), words.explain(batch.get(i), answer));
                    case OPEN -> {
                        if (!OTHER_SCRIPT.matcher(batch.get(i)).find() || words.german(answer)) {
                            doubtful.put(batch.get(i), answer);
                        }
                    }
                    case WRONG -> { }
                }
            }
        }
        // „Assorted Tempura“ auf einer japanischen Karte geht zurück ins Englische
        Map<Boolean, List<String>> scripts = doubtful.keySet().stream().collect(Collectors.partitioningBy(n -> OTHER_SCRIPT.matcher(n).find()));
        checkBack(scripts.get(true), language, doubtful, result);
        boolean mixed = names.stream().anyMatch(n -> OTHER_SCRIPT.matcher(n).find());
        checkBack(scripts.get(false), mixed ? Optional.ofNullable(language(scripts.get(false))).orElse("Englische") : language, doubtful, result);
        for (String name : open) {
            String list = result.containsKey(name) ? null : words.list(name);
            String known = result.containsKey(name) || list != null ? list : words.partial(name); // „Eintopf, Mochi u. a.“
            if (known != null) {
                result.put(name, known); // nicht schön, aber belegt
            }
        }
        return result;
    }

    /** Übernimmt fragliche Übersetzungen, deren Rückübersetzung wieder den Namen ergibt. */
    private void checkBack(List<String> names, String language, Map<String, String> doubtful, Map<String, String> result) {
        for (List<String> batch : language == null ? List.<List<String>>of() : batches(names)) {
            List<String> back = ask("Das sind Gerichte und Getränke einer Speisekarte auf Deutsch. Übersetze jede Zeile ins " + language
                    + ", so wie sie dort auf einer Speisekarte stehen würde. Nichts weglassen, nichts dazuerfinden. Keine Erklärungen.\n\n",
                    batch.stream().map(doubtful::get).toList(), null, 40);
            for (int i = 0; i < batch.size(); i++) {
                if (similar(batch.get(i), back.get(i)) && words.sameWords(batch.get(i), back.get(i))) {
                    result.put(batch.get(i), words.explain(batch.get(i), doubtful.get(batch.get(i))));
                }
            }
        }
    }

    private String glossary(List<String> names) {
        Map<String, String> entries = new LinkedHashMap<>();
        names.forEach(n -> words.find(n.replaceAll("[()（）]", " ")).known().forEach((word, entry) -> {
            if (!DishWords.plain(entry.german()).equals(word)) {
                entries.put(word, entry.german());
            }
        }));
        return entries.isEmpty() ? "" : "Wörterliste: " + String.join("; ", entries.entrySet().stream().map(e -> e.getKey() + " = " + e.getValue()).toList()) + "\n\n";
    }

    /** Die Sprache mit den meisten erkennbaren Zeilen; {@code null}, wenn keine zu erkennen ist. */
    static String language(List<String> names) {
        String best = null;
        long most = 0;
        for (Map.Entry<String, Pattern> language : LANGUAGES.entrySet()) {
            Predicate<String> speaks = n -> language.getValue().matcher(n).find();
            long hits = names.stream().filter(speaks).count();
            if (hits > most) {
                most = hits;
                best = language.getKey();
            }
        }
        return best;
    }

    /** Ob die Rückübersetzung wieder denselben Namen ergibt; Reihenfolge, Akzente und Endungen sind egal. */
    static boolean similar(String name, String back) {
        String a = DishWords.plain(name);
        String b = DishWords.plain(back);
        if (a.chars().anyMatch(c -> c > 0x2FFF)) {
            return ratio(a.replaceAll("[\\s\\p{Punct}・]", ""), b.replaceAll("[\\s\\p{Punct}・]", "")) >= 0.85;
        }
        List<String> left = Arrays.stream(a.split(" ")).filter(w -> w.length() > 2).toList();
        List<String> right = Arrays.stream(b.split(" ")).filter(w -> w.length() > 2).toList();
        return !left.isEmpty() && !right.isEmpty() && (share(left, right) + share(right, left)) / 2 >= 0.85;
    }

    private static double share(List<String> words, List<String> others) {
        return (double) words.stream().filter(w -> others.stream().anyMatch(o -> ratio(w, o) >= 0.75)).count() / words.size();
    }

    /** Anteil gemeinsamer Zeichen in gleicher Reihenfolge, 0 bis 1. */
    private static double ratio(String a, String b) {
        int[][] common = new int[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                common[i][j] = a.charAt(i - 1) == b.charAt(j - 1) ? common[i - 1][j - 1] + 1 : Math.max(common[i - 1][j], common[i][j - 1]);
            }
        }
        return a.isEmpty() || b.isEmpty() ? 0 : 2.0 * common[a.length()][b.length()] / (a.length() + b.length());
    }

    // ---------------------------------------------------------------- Rubriken

    private List<String> sections(List<Dish> dishes, List<String> shown) {
        String[] result = new String[dishes.size()];
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < result.length; i++) {
            Dish dish = dishes.get(i);
            result[i] = dish.line().section() != null && !misplaced(dish) ? dish.line().section() : words.section(dish.name());
            if (result[i] == null) {
                open.add(i);
            }
        }
        for (List<Integer> batch : batches(open)) {
            List<String> names = batch.stream().map(i -> shown.get(i).isEmpty() ? dishes.get(i).line().name() : shown.get(i)).toList();
            List<String> answers = ask(SORT, names, SECTIONS, 12);
            for (int i = 0; i < batch.size(); i++) {
                int dish = batch.get(i);
                boolean food = !words.ingredients(dishes.get(dish).line().name()).isEmpty();
                result[dish] = NONE.equals(answers.get(i)) && food ? "Hauptgericht" : answers.get(i);
            }
        }
        return Arrays.stream(result).map(s -> s == null ? NONE : s).toList();
    }

    /** Getränke und das Gedeck erkennt das Wörterbuch sicherer als die letzte Überschrift, die weiter oben steht. */
    private boolean misplaced(Dish dish) {
        return List.of("Vorspeise", "Hauptgericht").contains(dish.line().section()) && words.section(dish.name()) != null
                && (words.drink(dish.name()) || COVER.equals(words.whole(dish.name())));
    }

    // ---------------------------------------------------------------- Modell

    private static <T> List<List<T>> batches(List<T> all) {
        List<T> asked = all.subList(0, Math.min(MAX_ASKED, all.size()));
        List<List<T>> result = new ArrayList<>();
        for (int i = 0; i < asked.size(); i += BATCH) {
            result.add(asked.subList(i, Math.min(i + BATCH, asked.size())));
        }
        return result;
    }

    /** Eine Antwort je Zeile, in derselben Reihenfolge; leer, wo keine brauchbare kam. {@code choices}: erlaubte Werte neben „keins“. */
    private List<String> ask(String task, List<String> lines, List<String> choices, int tokensPerLine) {
        ObjectNode schema = json.createObjectNode().put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        ArrayNode required = schema.putArray("required");
        StringBuilder prompt = new StringBuilder(task);
        for (int i = 1; i <= lines.size(); i++) {
            String name = lines.get(i - 1);
            // Großbuchstaben hält das Modell für einen Eigennamen und übersetzt sie nicht
            String readable = name.equals(name.toUpperCase(Locale.ROOT)) && name.length() > 1 ? name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT) : name;
            prompt.append(i).append(": ").append(MenuPrices.clip(readable, 100)).append('\n');
            ObjectNode property = properties.putObject(String.valueOf(i)).put("type", "string");
            if (choices != null) {
                ArrayNode values = property.putArray("enum");
                choices.forEach(values::add);
                values.add(NONE);
            }
            required.add(String.valueOf(i));
        }
        JsonNode answer = llm.structuredOrFail(new TextUnderstanding.Task(SYSTEM, prompt.toString(), schema, tokensPerLine * lines.size() + 50)).orElse(null);
        List<String> result = new ArrayList<>();
        for (int i = 1; i <= lines.size(); i++) {
            String text = answer == null ? "" : answer.path(String.valueOf(i)).asString("").replaceAll("\\s+", " ").trim();
            result.add(text.length() > 120 ? "" : text);
        }
        return result;
    }
}
