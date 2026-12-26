package com.dmnkels.vacationplanner.integrations.menus;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Rubrik aus den Überschriften einer Karte (#111): „Entrantes“, „Postres“, „ドリンク“. Wo keine steht, entscheiden der
 * Name des Gerichts und zuletzt das Sprachmodell ({@link MenuClassifier}).
 */
final class MenuSections {

    private static final int MAX_HEADING = 45;
    private static final Map<String, Pattern> HEADINGS = new LinkedHashMap<>();

    static {
        heading("Vorspeise", "entrantes|entradas|aperitivos|botanas|picar|compartir|picoteo|empezar|comenzar|primeros|tapas|pintxos|raciones|tostas|ensaladas|sopas?|crudos|"
                + "petiscos|petiscar|começar|partilhar|salgados|saladas|crús|marinados|antipasti|insalate|zuppe|crudi|"
                + "entrées|partager|salades|soupes|vorspeisen|salate|suppen|starters?|appetizers?|salads?|soups?|snacks?|voorgerechten|soepen|salades|"
                + "前菜|サラダ|スープ|おつまみ|酒の肴|一品料理");
        heading("Hauptgericht", "principales|segundos|carnes?|pescados?|mariscos?|arroces|paellas?|pastas?|pizzas?|hamburguesas|burgers?|tacos|burritos|quesadillas|fajitas|nachos|taquería|taqueria|"
                + "bocadillos|bocatas|sandwich(?:es)?|wraps?|bowls?|parrilla|brasa|principais|peixes?|massas|primi|secondi|pizze|carne|pesce|plats|viandes|poissons|pâtes|croques|"
                + "hauptgerichte|hauptspeisen|fleischgerichte|fischgerichte|nudelgerichte|mains?|noodles|steaks?|meats?|(?!voor|bij|na)\\p{L}*gerechten|zeevruchten|nasi|bami|"
                + "パスタ|スパゲッティ|ピザ|ドリア|グラタン|肉料理|魚料理|ハンバーグ|カレー|ラーメン|丼|丼もの|丼物|ご飯もの|ご飯もん|お食事|麺類?|(?:温かい|冷たい)(?:うどん|そば)|揚げ物|焼き?物|刺身|寿司|"
                + "ステーキ|グリル|メイン|定食|鉄板");
        heading("Beilage", "guarniciones|guarnición|guarnições|acompañamientos?|acompañar|acompanhamentos?|acompanhar|extras|salsas|beilagen|soßen|saucen|sides?|dips|toppings?|contorni|"
                + "accompagnements|garnitures|bijgerechten|sauzen|サイドメニュー|サイド|トッピング");
        heading("Dessert", "postres?|dulces|helados|tartas|sobremesas?|gelados|dolci|gelati|desserts?|glaces|nachspeisen|nachtisch|kuchen|eis|sweets|cakes?|nagerechten|デザート|スイーツ|ケーキ|甘味");
        heading("Getraenk", "bebidas|refrescos|jugos|tragos|vinos?|cervezas|cócteles|cocteles|cocktails?|cafés?|cafes|infusiones|zumos|batidos|licores|smoothies|aguas|copas|sangrías?|"
                + "tintos|blancos|rosados?|espumosos|ginebras|ron(?:es)?|vinhos|cervejas|sumos|espumantes|cachaças|bevande|bibite|vini|birre|"
                + "boissons|vins|bières|rouges|blancs|rosés|jus|eaux|apéritifs?|digestifs?|cognacs?|champagnes?|prosecco|cava|rhums?|"
                + "getränke|heißgetränke|weine?|biere|bier|kaffee|tee|säfte|drinks?|beverages|refreshments|wines?|beers?|coffee|tea|juices?|spirits|"
                + "whisk(?:y|ys|ies|eys?)|vodkas?|gins?|tequilas?|brandy|verdejo|albariño|chardonnay|rioja|rueda|"
                + "dranken|frisdrank|ドリンク|飲み物|ワイン|グラスワイン|ビール|コーヒー|紅茶|アルコール|ノンアルコール|焼酎|日本酒|ハイボール|チューハイ|サワー|ウイスキー|ウィスキー|カクテル|梅酒");
    }

    /** Wörter, die neben dem eigentlichen Rubrikwort stehen dürfen. */
    private static final Pattern FILLER = Pattern.compile("(?iU)a|à|al|la|las|lo|los|les|el|de|del|para|por|y|e|o|et|con|com|sin|en|nuestr[oa]s|nossos|nossas|our|unsere?|the|and|und|or|di|da|do|du|au|aux|from|zum|vom|van|"
            + "casa|mar|mer|platos?|pratos?|platti|dishes|courses?|menu|menú|carta|alcohol|gas|gluten|hot|cold|warme?|kalte?|koude|fr[ií][oa]s|calientes|chaud(?:e?s)|froid(?:e?s)|frais|fraîches|"
            + "tint[oa]s?|blanc[oa]s?|rosad[oa]s?|red|white|verre|copa|glass|pression|tap|fles|vie|naturales|otr[oa]s|outr[oa]s|classiques|"
            + "caser[oa]s|artesan[oa]s|artesanales|clásic[oa]s|especial(?:es)?|especiais|specials?|premium|vegan[oa]s?|vegetarian[oa]s|frescas?|frescos?|small|große?|kleine?");
    /** Nur auf zweisprachigen Karten eine Rubrik („PATO | DUCK“); allein ist „Pato“ ein Gericht. */
    private static final Pattern FOODS = Pattern.compile("(?iU)vaca|ternera|vitela|beef|veal|porco|cerdo|pork|galinha|frango|pollo|chicken|pato|duck|borrego|cordero|lamb|"
            + "camarão|camarões|gambas|prawns?|shrimps?|lulas|polvo|squid|octopus|arroz|rice|fish|seafood|marisco");
    private static final Pattern BRACKETS = Pattern.compile("[(（][^)）]*[)）]?");
    /** „パスタメニュー“, „麺類各種“: Das Rubrikwort steht davor. */
    private static final Pattern MENU = Pattern.compile("(?i)(?<=[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー])(?:メニュー|menu|各種|一覧|単品)$");

    private MenuSections() {
    }

    /**
     * Rubrik einer Überschrift; {@code null}, wenn die Zeile keine ist. {@code strict}: Jedes Wort muss bekannt sein, denn
     * „Pizza Diavolo“ ist ein Gericht. Sonst genügt ein Rubrikwort („Entrantes y botanas“). Bei „Refrescos / Frisdrank“
     * genügt es, wenn eine der beiden Sprachen bekannt ist.
     */
    static String heading(String line, boolean strict) {
        if (line.length() > MAX_HEADING) {
            return null;
        }
        String[] sides = BRACKETS.matcher(line).replaceAll(" ").split("\\s[|/]\\s");
        return Arrays.stream(sides).map(s -> section(s, strict, sides.length > 1)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static String section(String text, boolean strict, boolean bilingual) {
        String section = null;
        for (String part : text.toLowerCase(Locale.ROOT).split("[\\s&/+·|,.:;–—\\-＆・…*\"“”„«»☆★◆◇■□●○▪•]+")) {
            String word = MENU.matcher(part).replaceAll("");
            String known = HEADINGS.entrySet().stream().filter(e -> e.getValue().matcher(word).matches()).findFirst().map(Map.Entry::getKey)
                    .orElse(bilingual && FOODS.matcher(word).matches() ? "Hauptgericht" : null);
            if (known != null) {
                section = section == null ? known : section;
            } else if (strict && !word.isEmpty() && !FILLER.matcher(word).matches()) {
                return null;
            }
        }
        return section;
    }

    private static void heading(String section, String words) {
        HEADINGS.put(section, Pattern.compile("(?iU)" + words));
    }
}
