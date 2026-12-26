package com.dmnkels.vacationplanner.integrations.menus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Preise auf einer Speisekarte erkennen (#116, Stufe 1 ohne LLM): je Zeile ein Betrag mit Währungszeichen davor oder
 * dahinter – „Pasta 14,50 €“, „€ 9.90“, „ラーメン ¥980“, „980円“, „CHF 18.50“, „1,480 yen“. Zahlen ohne Währung zählen nicht:
 * Auf Karten stehen auch Mengen, Uhrzeiten und Telefonnummern. Steht der Preis allein in seiner Zeile, gehört der Name
 * aus den Zeilen davor dazu.
 */
public final class MenuPrices {

    /**
     * Eine Zeile mit erkanntem Preis, möglichst mit dem Namen des Gerichts. {@code section}: Rubrik aus der Überschrift
     * darüber, sonst {@code null}.
     */
    public record PriceLine(String line, BigDecimal amount, String currency, String section) {

        PriceLine(String line, BigDecimal amount, String currency) {
            this(line, amount, currency, null);
        }

        /** Das Gericht ohne Preis, Punkte und Mengenangaben am Rand: „Papas arrugadas ........ 6,50 €“ → „Papas arrugadas“. */
        String name() {
            return MenuPrices.name(line);
        }

        /** Wofür der Preis gilt, wenn die Karte es dazuschreibt: „72 €/kg“ → „pro kg“; sonst leer. */
        String unit() {
            return MenuPrices.unit(line, amount);
        }
    }

    /** Ein Preis im Text, Ziffern und Währung von {@code start} bis {@code end}. */
    public record Price(BigDecimal amount, String currency, int start, int end) {
    }

    static final int MAX_LINES = 80;
    static final int MAX_NAME = 150;
    private static final Set<String> NO_DECIMALS = Set.of("JPY", "KRW", "VND", "IDR", "HUF", "CLP", "ISK", "TWD");
    /** Auch „12’90 €“ und „18 ,50 €“. */
    private static final String NUMBER = "(\\d{1,3}(?:[.,  ]\\d{3})+|\\d+)(?: ?[.,'’´](\\d{1,2}|-{1,2}))?";
    private static final String SYMBOL = "€|EUR|\\$|USD|US\\$|£|GBP|¥|￥|円|JPY|CHF|Fr\\.|SFr\\.|₩|KRW|฿|THB|Kč|CZK|zł|PLN|kr|SEK|NOK|DKK|₫|VND|Rp|IDR|R\\$|BRL|AED|MAD|TL|₺|TRY|[Yy]en|YEN|[Ee]uros?|EUROS?|[Bb]aht";
    /** „12€50“ */
    private static final Pattern FRENCH = Pattern.compile("(?<![\\d.,])(\\d{1,3})€(\\d{2})(?![\\d.,]| ?(?:€|gr?\\b|[cm]?l\\b|kg))");
    private static final Pattern BEFORE = Pattern.compile("(?<![A-Za-z])((?!円)(?:" + SYMBOL + "))[\\s\\p{Z}]?" + NUMBER);
    private static final Pattern AFTER = Pattern.compile(NUMBER + "[\\s\\p{Z}]?(" + SYMBOL + ")(?![A-Za-z])");

    /** Wörter neben einem Preis, die kein Gericht benennen: Größe, Steuer, „Preis“, der Knopf zum Bestellen. */
    private static final Pattern NO_NAME = Pattern.compile("(?iU)\\b(preis|price|precio|prix|prezzo|prijs|preço|inkl|incl|incluid[oa]s?|included|mwst|iva|tva|tax|buy|order|bestel(?:len)?|pedir|comprar|"
            + "unidad(?:es)?|\\d*uni?ds?|uds?|tapas?|person|personas?|personnes?|personen|pessoas?|pers|pax|pro|per|por|par|je|ab|stück|stuk|piezas?|pièces?|pieces?|pcs|pezz[io]|kilo|"
            + "copas?|copos?|glas|glass|verre|bicchiere|calice|botellas?|garrafas?|flasche|fles|bottles?|bouteilles?|bottiglia|jarras?|jarros?|jugs?|pitchers?|carafes?|caraffa|pichets?|karaf|"
            + "dose|raci[oó]n|raciones|porci[oó]n|portion|porzione|portie|enter[ao]|inteir[ao]|intera|entière|media|meia|mezza|demi|klein|gro(?:ß|ss)|mittel|small|medium|large|all|each|from|starting|desde|vanaf|partir|partire)\\b|販売価格|宅配価格|価格|税込|税抜|税別");
    /** „並盛 718円“, „(ショット)“: nur eine Portion; der Name steht darüber. */
    private static final Pattern ONLY_SIZE = Pattern.compile("(?:並盛?り?|大盛り?|特盛り?|中盛り?|小盛り?|普通盛?り?|半玉|[\\d.一二三]+玉|通常|セール|一般|会員|定価|ハーフ|シングル|ダブル|ショット|グラス|ボトル|デカンタ|ジョッキ|ピッチャー|単品|レギュラー|ラージ|スモール|[一二三\\d]+人前|[\\s\\d\\p{Punct}（）：・／＋−ー～]|(?<![A-Za-z])[SML](?![A-Za-z]))+");
    /** „191円（税込 210円）“: Der Betrag mit Steuer ist der, den man bezahlt. */
    private static final Pattern WITH_TAX = Pattern.compile("税込[^\\d]{0,4}(?=\\d)");
    private static final Pattern EDGES = Pattern.compile("^[\\s\\p{Punct}\\p{InGeneralPunctuation}※・＋〜～⚫\uFE0E●■◆&&[^(“„\"]]+|[\\s\\p{Punct}\\p{InGeneralPunctuation}・＋〜～&&[^)”\"!?]]+$");
    /** Hinweise, Rabatte, Gebühren und Zugaben mit Betrag sind kein Gericht. */
    private static final Pattern NOTE = Pattern.compile("(?iU)^[※*]|^サイズ|^\\W*extra\\b|\\bextra ?:|\\bberekenen\\b|[引割]引|引き）|クーポン|送料|曜日|定休|営業|(?<!\\p{L})(descuento|rabatt|discount|gutschein|voucher|gift card|tarjeta regalo|bono regalo|cheque regalo|carte cadeau|buono regalo|cadeaubon|envío|servicio|lieferung|delivery|mindestbestellwert|pedido mínimo)(?!\\p{L})");
    /** Ein ganzer japanischer Satz ist Werbung oder ein Hinweis, kein Name. */
    private static final Pattern SENTENCE = Pattern.compile("。|ください");
    private static final Pattern NO_NAME_ASIAN = Pattern.compile("販売価格|宅配価格|価格|税込|税抜|税別");
    /** „…, supplément saumon +5 €“, „… – add salmon: €5“: ein Aufpreis, nicht der Preis des Gerichts. */
    private static final Pattern SURCHARGE = Pattern.compile("(?iU)(?: – |[,;:(] ?| )(?:supplément|supplement|suplemento|supplemento|toeslag|aufpreis|add)\\b[^–€$£]*?(?:(?<=\\d) ?[€$£]|[€$£] ?\\d+(?:[.,]\\d+)?)\\)?");
    /** „NOVO Arroz de Polvo“, aber „New York Cheesecake“. */
    private static final Pattern BADGE = Pattern.compile("^(?:NOVO|NOVA|NUEVO|NUEVA|NEW|NEU|NOUVEAU|NUOVO|NIEUW)!? +(?=\\p{Lu})(?!(?i:york|orleans|england|zealand))");
    /** „Coca Cola XL 7.50 3.90 €“: der Preis der anderen Größe. */
    private static final Pattern OTHER_SIZE = Pattern.compile("(?: (?:X ?L|[SML]))? \\d{1,3}[.,]\\d{2}$");
    /** „Premium Steak From 7,000 yen“, „チーズ・納豆 ALL 120 yen“: Das letzte Wort gehört zum Preis. */
    private static final Pattern PRICE_WORD = Pattern.compile("(?iU) (?:(?:starting |[àa] partir )?(?:from|ab|desde|vanaf|dès|de|da)|all|each)$");
    /** „豚しゃぶ・えのき・椎茸・舞茸“: eine Zutatenliste. */
    private static final Pattern LISTED = Pattern.compile("(?:[^・、]+[・、]){3}");
    /** „牛肉 【ダブル 1600円】“: Die schließende Klammer steht hinter dem Preis. */
    private static final Pattern UNCLOSED = Pattern.compile("[(（\\[【](?=[^)）\\]】]*$)");
    private static final Pattern SIGN = Pattern.compile("[+＋]\\s*$|(?<=[:：])−$");
    private static final Pattern ASIAN = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\p{IsThai}]");

    /** „de Biscaia na parrilla 12,50 €“: Der Anfang des Namens steht in der Zeile darüber. */
    private static final Pattern CONTINUES = Pattern.compile("^[(\"“„«']*\\p{Ll}|^\\(");
    /** Damit geht ein Name weiter; ohne ein solches Wort und mit Kommas ist es die Beschreibung. */
    private static final Pattern CONNECTS = Pattern.compile("(?iU)^\\(|^(?:de|del|da|do|dos|das|di|du|des|della|dello|al|alla|alle|allo|ai|à|au|aux|a|com|con|with|avec|mit|met|"
            + "e|y|et|and|und|en|em|in|na|no|nas|nos|sobre|sur|on|of|van|von|vom|como|para|servid[oa]s?|recheado|relleno)\\b");
    private static final Pattern FINISHED = Pattern.compile("[.!?:;]$");
    private static final int MAX_FRONT = 90;
    /** Bis zu dieser Länge ist alles Name, danach folgt die Beschreibung. */
    static final int LONG_NAME = 60;

    /** „9 € (½ dose) · 15 €“ und „½ ración 5 € · ración 9 €“: Es zählt der Preis der ganzen Portion. „½ l“ und „½ botella“ sind Größen. */
    private static final String HALF = "(?:½|1/2|medias?|meias?|medio|mezz[ao]|demi|halbe?|halve|half)";
    private static final String PORTION = "[ -]?(?:dose|raci[oó]n|por[cç][aã]o|porci[oó]n|portion|porzione|portie)";
    private static final String ENTIRE = "(?:enter[ao]|inteir[ao]|intera|entière)";
    /** „(4 uds.)“, „70gr“ hinter dem Wort für die Portion. */
    private static final String COUNT = "(?: ?\\(?\\d+ ?(?:u|uds?|unds?|unid\\p{L}*|piezas?|gr?)\\b\\.?\\)?)?";
    private static final String NO_VOLUME = "(?!\\p{L}| ?(?:[cd]?l|kg|lit\\p{L}+|bot\\p{L}*|bout\\p{L}+|fl\\p{L}+|pint\\p{L}*|do[czu]\\p{L}+)\\b)";
    private static final Pattern HALF_AFTER = Pattern.compile("(?iU)^[\\s(\\[/·.-]*" + HALF + NO_VOLUME);
    /** „½ St. Marcellin“, „1/2 pollo asado“: Die Hälfte geht in der Übersetzung sonst verloren. */
    private static final Pattern HALF_FRONT = Pattern.compile("(?iU)^\\W*(?:½|1/2)" + NO_VOLUME + "(?:" + PORTION + "(?: de)?)?\\s*(?=\\p{L}{3}|St\\b)");
    private static final Pattern HALF_BEFORE = Pattern.compile("(?iU)[\\s(·.,:-]*(?<!\\p{L})(?:" + HALF + PORTION + "|½|1/2|(?<=\\()" + HALF + ")[\\s:.)]*$");
    /** „1/2“, „Media ración“, „Media (4U)“: steht allein neben oder über einem Preis. */
    private static final Pattern HALF_SIZE = Pattern.compile("(?iU)\\W*(?:" + HALF + PORTION + "|½|1/2|media|meia|mezza|halbe|halve|half)" + COUNT + "\\W*");
    private static final Pattern TAPA_SIZE = Pattern.compile("(?iU)\\W*tapas?" + COUNT + "\\W*");
    /** „Tapa 2,70 € · Media (4 uds.) 5,30 € · Ración 10,50 €“: das Wort direkt vor dem Preis. */
    private static final Pattern LESS = Pattern.compile("(?iU)[\\s(·.,:/-]*(?<!\\p{L})(?:" + HALF + "(?:" + PORTION + ")?|tapas?)" + COUNT + "[\\s:.)]*$");
    private static final Pattern WHOLE = Pattern.compile("(?iU)[\\s(·.,:/-]*(?<!\\p{L})(?:1 )?(?:" + PORTION + "(?: " + ENTIRE + ")?|" + ENTIRE + ")" + COUNT + "[\\s:.)]*$");
    /** „Jamón ibérico RACIÓN ENTERA“: gilt ohnehin. */
    private static final Pattern ENTIRE_PORTION = Pattern.compile("(?iU)[\\s(·.,:/-]*(?<!\\p{L})" + PORTION + " " + ENTIRE + COUNT + "[\\s:.)]*$");
    private static final Pattern HALF_PORTION = Pattern.compile("(?iU)(?<!\\p{L})" + HALF + PORTION);
    private static final String OFFER = "(?:tambi[eé]n|tamb[eé]m|anche|aussi|auch|also|ook|posib\\p{L}+|poss\\p{L}+|disponib\\p{L}+|dispon[ií]v\\p{L}+|available|erhältlich|möglich|opci\\p{L}+|op[cç]\\p{L}+|pued\\p{L}+|pod\\p{L}+)";
    /** „Jamón (también media ración) 18 €“: nur ein Hinweis, der Preis gilt für die ganze Portion. */
    private static final Pattern OFFERED = Pattern.compile("(?iU)(?<=\\p{L}{3}|\\))[\\s(·.,:–-]+(?:se )?(?:" + OFFER + "(?: \\p{L}+){0,3} " + HALF + PORTION + "|" + HALF + PORTION + "(?: \\p{L}+)? " + OFFER + ")(?!\\p{L})\\W*");

    private static final Pattern QUANTITY = Pattern.compile("(?iU)^ ?(?:uds?|unds?|unid\\p{L}*|piezas?|pers\\p{L}*|pax|stück|pcs|pi[eè]ces|pezzi|gr?|kg|cl|ml|l)\\b");

    /** „14,50“ zeigt das Dezimalzeichen der Karte; „5,830 €“ ist daneben kein Tausender, sondern ein Tippfehler. */
    private static final Pattern CENTS = Pattern.compile("\\d([.,])\\d{2}(?!\\d)");
    private static final Pattern GROUPED = Pattern.compile("(?<!\\d)\\d{1,3}([.,])\\d{3}(?![\\d.,])");
    private static final int MIN_CENTS = 3;

    private static final Map<String, Pattern> UNITS = new LinkedHashMap<>();
    /** Glas und Flasche sind zwei Angebote, beide stehen in der Liste; von „S“, „M“ und „L“ zählt nur der erste Preis. */
    private static final Set<String> VESSELS = Set.of("pro Glas", "pro Krug", "pro Karaffe", "pro Flasche");
    /** „(pro 100 g)“, „(pro kg)“: kein Preis für ein Gericht. */
    private static final Pattern BY_WEIGHT = Pattern.compile("\\(pro (?:100 g|kg)\\)$");

    static {
        unit("pro 100 g", "100 ?gr?(?:amm|ammes|amos|ammi)?");
        unit("pro kg", "(?:1 ?)?k(?:g|ilo)s?");
        unit("pro Person", "pers(?:onas?|onnes?|one?|onen|oon)?|pessoas?|pax|p");
        unit("pro Glas", "copas?|copos?|glass|glas|verre|bicchiere|calice");
        unit("pro Krug", "jarras?|jarros?|jugs?|pitchers?");
        unit("pro Karaffe", "carafes?|caraffa|pichets?|karaf");
        unit("pro Flasche", "botellas?|garrafas?|flasche|bottles?|bouteilles?|bottiglia|fles");
        unit("pro Stück", "uds?|unds?|unid(?:ad|ade)?|piezas?|pi[eè]ces?|pcs?|pezzo|stuk|stück");
    }

    private static void unit(String german, String words) {
        String front = "(?:/|(?:por|per|par|pro|al?|la|le|il|je|the) )\\s*(?:l['’]|(?:la|le|il|el|o|a|cada) )?";
        String alone = german.equals("pro Person") ? "|p\\. ?p\\.|pp|p/p|pers\\.|pax" : "";
        UNITS.put(german, Pattern.compile("(?iU)^\\s*(?:" + front + "(?:" + words + ")" + alone + ")(?!\\p{L})"));
    }

    /** „Ouzo 200ml - 8.50“: eine Zahl mit zwei Nachkommastellen am Ende, keine Uhrzeit „12.00 - 15.00“. */
    static final Pattern PLAIN = Pattern.compile("(?<![\\d.,:/])(?<!\\d\\s?[-–—]\\s?)\\d{1,3}[.,]\\d{2}$");
    /** So viele solche Zahlen machen eine Karte, die ihre Währung nicht nennt. */
    static final int MIN_PLAIN = 8;

    private MenuPrices() {
    }

    /** So beginnt {@link MenuReader} eine Zeile aus {@code <h1>} bis {@code <h6>}; danach folgt die Ebene. */
    static final char HEADING = '\u0001';
    /** Trennt den Namen eines Gerichts von seiner Beschreibung. */
    static final String DESCRIPTION = " – ";
    /** So beginnt {@link MenuReader} den Text eines PDFs. */
    static final char PDF = '\u0002';

    /** Eine Textzeile; {@code level} 1–6 bei einer Überschrift der Webseite, sonst 0. */
    private record Line(String text, int level, PriceLine price) {

        /** Nur ein Preis: Der Name steht darüber. */
        boolean bare() {
            return price != null && !named(text);
        }

        /** Text ohne Preis, der auch kein Gericht benennt: „Copa“, „1/2“, „RACIÓN“. */
        boolean label() {
            return price == null && level == 0 && !named(text);
        }

        /** Ein Preis mit dem Ende eines Namens, der in der Zeile darüber anfängt. */
        boolean continues() {
            return price != null && CONTINUES.matcher(text).find() && named(text);
        }

        static Line of(String raw) {
            boolean heading = raw.length() > 1 && raw.charAt(0) == HEADING;
            String text = SURCHARGE.matcher((heading ? raw.substring(2) : raw).replaceFirst("(?<=.)※.*$", "")).replaceAll("").strip();
            return new Line(text, heading ? raw.charAt(1) - '0' : 0, find(text));
        }
    }

    /**
     * Höchstens {@value #MAX_LINES} Zeilen, gleiche Zeilen nur einmal. Eine Zeile nur mit Preis bekommt die Überschrift
     * ihres Gerichts davor, sonst die letzten beiden Zeilen seit dem vorigen Preis. Fehlt dort ein Name (zweite Größe
     * desselben Gerichts), bleibt sie ohne; nur Glas, Krug und Flasche stehen jeweils mit dem Namen da.
     * Überschriften gehören zu keinem Gericht, sie geben die Rubrik an. In einem PDF ist die Reihenfolge der Zeilen nicht
     * verlässlich: Dort zählt als Name nur, was in derselben Zeile steht – und der Anfang darüber, wenn sie klein beginnt.
     */
    public static List<PriceLine> extract(String raw) {
        boolean pdf = !raw.isEmpty() && raw.charAt(0) == PDF;
        String text = pdf ? raw.substring(1) : raw;
        List<PriceLine> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        List<String> before = new ArrayList<>();
        String section = null;
        int level = 0;
        int dishes = 0; // Ebene der Überschriften, die Gerichte nennen
        List<Line> lines = text.lines().map(l -> FRENCH.matcher(l.replaceAll("[\\s\\p{Z}]+", " ").strip()).replaceAll("$1,$2 €")).filter(l -> !l.isEmpty() && l.length() <= 200)
                .map(Line::of).filter(l -> !l.text().isEmpty() && !NOTE.matcher(l.text()).find()).toList();
        if (pdf && poster(lines)) {
            return List.of();
        }
        lines = pdf ? lines : columns(portions(lines));
        Map<String, Long> often = lines.stream().filter(l -> l.price() == null).collect(Collectors.groupingBy(Line::text, Collectors.counting()));
        Set<String> headings = new LinkedHashSet<>();
        boolean capitals = capitals(lines);
        String decimal = decimal(lines);
        String front = ""; // Anfang des umbrochenen Namens, auch für „mit heißem Kaffee“, „mit Eiskaffee“ darunter
        String title = ""; // Überschrift, unter der nur ein Gericht steht
        String dish = ""; // Name über dem letzten bloßen Preis, auch für „19,95 € / Jarra“ darunter
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (line.price() == null) {
                // direkt über einem bloßen Preis steht immer der Name, auch wenn er wie eine Rubrik klingt
                boolean name = i + 1 < lines.size() && (lines.get(i + 1).bare()
                        || capitals && lines.get(i + 1).continues() && MenuSections.heading(line.text(), true) == null);
                boolean one = line.level() > 0 && singleDish(lines, i, often);
                // „Del huerto“ auf derselben Ebene wie „Entrantes“ ist eine unbekannte Rubrik, auch mit nur einem Gericht
                boolean single = one && (line.level() > level || level > 5);
                boolean group = !name && line.level() > 0 && startsGroup(lines, i);
                // „Nachos Veganos“ zwischen „Nachos Diablo“ und „Nachos Supremos“ ist keine Rubrik, „Con ron“ unter „Daiquiri“ auch nicht
                boolean dishText = single && line.level() == dishes || line.level() == 0 && !title.isEmpty();
                String heading = name || dishText ? null : MenuSections.heading(line.text(), !group);
                if (heading != null || group && line.level() <= level) {
                    if (line.level() > 0 || headings.contains(line.text())) {
                        headings.clear();
                    }
                    headings.add(line.text());
                    section = headings.size() > 2 ? null : heading; // viele Rubriken ohne Gericht dazwischen: das Menü der Webseite
                    level = line.level() == 0 ? 6 : line.level();
                    before.clear();
                    front = "";
                    title = "";
                    dish = "";
                } else if (named(line.text()) && (name || often.get(line.text()) < 3 && !SENTENCE.matcher(line.text()).find())) {
                    if (one || line.level() > 0 && name && lines.get(Math.max(0, i - 1)).level() == 0) {
                        // was darüber steht, beschreibt das Gericht davor – außer „Cheese curry“ über „チーズカレー“
                        before.subList(0, name && translated(before, line) ? before.size() - 1 : before.size()).clear();
                    }
                    title = single ? line.text() : title;
                    dishes = single ? line.level() : dishes;
                    before.add(line.text()); // was sich ständig wiederholt, ist ein Knopf („Bestellen“)
                    dish = "";
                }
                continue;
            }
            if (pdf && heading(line, lines)) { // „CARNES 8 €“: In der Spalte daneben steht der Preis eines anderen Gerichts
                section = MenuSections.heading(name(line.text()), true);
                front = "";
                before.clear();
                continue;
            }
            String whole = line.text();
            if (capitals && line.continues()) {
                front = before.isEmpty() ? front : front(before);
                whole = joined(front, whole);
            } else {
                front = "";
                if (line.bare() && !before.isEmpty() && !pdf) {
                    dish = clip(String.join(DESCRIPTION, nameAbove(title, before)), MAX_NAME);
                    whole = dish + " " + whole;
                } else if (line.bare() && !dish.isEmpty() && VESSELS.contains(line.price().unit())) {
                    whole = dish + " " + whole;
                } else {
                    dish = "";
                }
            }
            title = "";
            before.clear();
            headings.clear();
            String name = DishWords.plain(name(whole));
            if (!mistyped(line, decimal) && seen.add(name.isEmpty() ? whole : name + " " + line.price().amount().stripTrailingZeros())) {
                result.add(new PriceLine(whole, line.price().amount(), line.price().currency(), section));
                if (result.size() >= MAX_LINES) {
                    break;
                }
            }
        }
        return result;
    }

    /**
     * Mehrere Preise unter einem Namen: Gibt es eine ganze Portion, fällt die halbe weg („1/2“, „8,95 €“, „RACIÓN“,
     * „12,95 €“). „Copa“ und „7,95 €“ werden zu „7,95 € / Copa“.
     */
    private static List<Line> portions(List<Line> lines) {
        List<Line> result = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            int end = i;
            while (end < lines.size() && (lines.get(end).bare() || lines.get(end).label())) {
                end++;
            }
            List<Line> group = lines.subList(i, end);
            if (group.stream().noneMatch(Line::bare)) {
                result.add(lines.get(i));
                continue;
            }
            BigDecimal most = group.stream().filter(Line::bare).map(l -> l.price().amount()).max(Comparator.naturalOrder()).orElseThrow();
            // „3 €“, „Copa“, „15 €“, „Botella“: Hier steht die Größe unter ihrem Preis
            boolean below = group.size() > 3 && group.getFirst().bare() && group.getLast().label()
                    && IntStream.range(1, group.size()).allMatch(g -> group.get(g).bare() != group.get(g - 1).bare());
            for (int g = 0; g < group.size(); g++) {
                Line line = group.get(g);
                Line label = below && line.bare() ? group.get(g + 1) : g == 0 ? null : group.get(g - 1);
                String size = line.bare() ? size(line, label) : "";
                boolean half = HALF_SIZE.matcher(size).matches();
                boolean less = half || TAPA_SIZE.matcher(size).matches();
                if (line.bare() && !(less && line.price().amount().compareTo(most) < 0)) {
                    Price first = all(line.text()).getFirst();
                    result.add(half || !measure(" / " + size).isEmpty() ? Line.of(line.text().substring(first.start(), first.end()) + " / " + size) : line);
                }
            }
            i = end - 1;
        }
        return result;
    }

    /** Was vor, über oder unter einem bloßen Preis steht: „Copa“, „1/2“; leer, wenn schon etwas dahinter steht („9 €/copa“). */
    private static String size(Line line, Line label) {
        Price first = all(line.text()).getFirst();
        String own = line.text().substring(0, first.start()).strip();
        if (line.text().substring(first.end()).codePoints().anyMatch(Character::isLetterOrDigit)) {
            return "";
        }
        return own.isEmpty() && label != null && label.label() ? label.text() : own;
    }

    /**
     * Erst alle Namen, dann alle Preise – so kommen zwei Spalten einer Webseite an. Sind es gleich viele, gehört der erste
     * Preis zum ersten Namen. Sonst weiß niemand, was zusammengehört, und die Namen fallen weg. Steigende Preise unter
     * wenigen Zeilen sind dagegen die Größen eines Gerichts.
     */
    private static List<Line> columns(List<Line> lines) {
        List<Line> result = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            int end = i;
            while (end < lines.size() && lines.get(end).bare()) {
                end++;
            }
            List<Line> prices = lines.subList(i, end);
            if (prices.size() < 3) {
                result.add(lines.get(i));
                continue;
            }
            int from = result.size();
            while (from > 0 && result.get(from - 1).price() == null && result.get(from - 1).level() == 0) {
                from--;
            }
            List<Line> names = result.subList(from, result.size());
            List<Line> named = names.stream().filter(l -> named(l.text())).toList();
            boolean sizes = IntStream.range(1, prices.size()).allMatch(p -> prices.get(p - 1).price().amount().compareTo(prices.get(p).price().amount()) < 0);
            boolean pairs = named.size() == prices.size() && (!sizes || prices.size() > 3);
            if (pairs || named.size() > 2 && !sizes) {
                names.clear();
            }
            IntStream.range(0, prices.size()).mapToObj(p -> pairs ? Line.of(named.get(p).text() + " " + prices.get(p).text()) : prices.get(p)).forEach(result::add);
            i = end - 1;
        }
        return result;
    }

    /**
     * Ob unter dieser Überschrift nur ein Gericht steht: Nach seinem Preis kommt bis zur nächsten Überschrift kein Name
     * mehr – oder es ist ein Getränk mit einem Preis fürs Glas und einem für den Krug.
     */
    private static boolean singleDish(List<Line> lines, int index, Map<String, Long> often) {
        int priced = 0;
        int vessels = 0;
        for (Line next : lines.subList(index + 1, lines.size())) {
            if (next.level() > 0) {
                break;
            }
            if (next.price() != null ? !next.bare() : priced > 0 && named(next.text()) && often.get(next.text()) < 3) {
                return vessels > 1;
            }
            priced += next.price() != null ? 1 : 0;
            vessels += next.price() != null && VESSELS.contains(next.price().unit()) ? 1 : 0;
        }
        return priced > 0;
    }

    /**
     * „Frozen Margaritas“ und darunter Zutaten und Sorten: Die Überschrift ist der Name. Ohne sie sind es die letzten beiden
     * Zeilen über dem Preis; eine Zutatenliste direkt über dem Namen gehört noch zum Gericht davor.
     */
    private static List<String> nameAbove(String title, List<String> before) {
        if (!title.isEmpty() && before.size() > 2) {
            return List.of(title, String.join(" ", before.subList(1, before.size())));
        }
        List<String> last = before.subList(Math.max(0, before.size() - 2), before.size());
        boolean listFirst = last.size() == 2 && LISTED.matcher(last.getFirst()).find() && !LISTED.matcher(last.getLast()).find();
        return listFirst ? last.subList(1, 2) : last;
    }

    /** „Cheese curry“ über „チーズカレー“: derselbe Name in anderer Schrift. */
    private static boolean translated(List<String> before, Line line) {
        return !before.isEmpty() && ASIAN.matcher(before.getLast()).find() != ASIAN.matcher(line.text()).find();
    }

    /** Ob die Namen der Karte groß anfangen, in der Zeile des Preises oder darüber; sonst sagt ein kleiner Anfang nichts. */
    private static boolean capitals(List<Line> lines) {
        int named = 0;
        int capitals = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).price() == null || lines.get(i).bare()) {
                continue;
            }
            named++;
            Line above = i == 0 ? null : lines.get(i - 1);
            boolean broken = above != null && above.price() == null && !CONTINUES.matcher(above.text()).find() && MenuSections.heading(above.text(), true) == null;
            capitals += broken || !lines.get(i).continues() ? 1 : 0;
        }
        return capitals * 5 >= named * 3;
    }

    /** Eine Rubrik in Großbuchstaben, obwohl die Gerichte der Karte normal geschrieben sind. */
    private static boolean heading(Line line, List<Line> lines) {
        String name = name(line.text());
        return shouted(name) && MenuSections.heading(name, true) != null
                && lines.stream().filter(l -> l.price() != null && shouted(name(l.text()))).count() * 3 < lines.stream().filter(l -> l.price() != null).count();
    }

    private static boolean shouted(String name) {
        return name.length() > 3 && name.equals(name.toUpperCase(Locale.ROOT)) && !name.equals(name.toLowerCase(Locale.ROOT));
    }

    /** Die Zeilen über einer klein beginnenden bis zu der, mit der der Name anfängt; leer, wenn dort ein Satz endet. */
    private static String front(List<String> before) {
        for (int i = before.size() - 1; i >= Math.max(0, before.size() - 3); i--) {
            if (before.get(i).length() > MAX_FRONT || FINISHED.matcher(before.get(i)).find()) {
                return "";
            }
            if (!CONTINUES.matcher(before.get(i)).find()) {
                return String.join(" ", before.subList(i, before.size()));
            }
        }
        return "";
    }

    /** „Morcela“ + „de Biscaia na parrilla 16 €“; „Margherita“ + „tomate, mozzarella 8 €“ wird Name und Beschreibung. */
    private static String joined(String front, String line) {
        if (front.isEmpty()) {
            return line;
        }
        String name = name(line);
        boolean one = front.length() + name.length() < LONG_NAME && (CONNECTS.matcher(line).find() || !name.contains(","));
        return clip(front, MAX_NAME) + (one ? " " : DESCRIPTION) + line;
    }

    /** Das Dezimalzeichen der Karte, wenn es oft genug vorkommt; sonst {@code null}. */
    private static String decimal(List<Line> lines) {
        return lines.stream().filter(l -> l.price() != null).flatMap(l -> all(l.text()).stream().map(p -> l.text().substring(p.start(), p.end())))
                .map(CENTS::matcher).filter(Matcher::find).map(m -> m.group(1)).collect(Collectors.groupingBy(c -> c, Collectors.counting()))
                .entrySet().stream().filter(e -> e.getValue() >= MIN_CENTS).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    /** „5,830 €“ auf einer Karte mit „14,50 €“: Welcher Preis gemeint ist, weiß niemand. */
    private static boolean mistyped(Line line, String decimal) {
        return decimal != null && !NO_DECIMALS.contains(line.price().currency()) && all(line.text()).stream()
                .map(p -> GROUPED.matcher(line.text().substring(p.start(), p.end()))).anyMatch(m -> m.find() && m.group(1).equals(decimal));
    }

    /** Stehen die Preise mal vor, mal hinter dem Namen, ist das PDF frei gestaltet: Dann passt der Preis nicht sicher zum Namen. */
    private static boolean poster(List<Line> lines) {
        List<Line> priced = lines.stream().filter(l -> l.price() != null).toList();
        long after = priced.stream().filter(l -> named(l.text().substring(0, all(l.text()).get(0).start()))).count();
        return Math.min(after, priced.size() - after) * 5 > priced.size();
    }

    /** Ob nach dieser Überschrift Gerichte mit eigenem Namen kommen – sonst ist sie selbst der Name eines Gerichts. */
    private static boolean startsGroup(List<Line> lines, int index) {
        for (Line next : lines.subList(index + 1, lines.size())) {
            if (next.level() > 0 || next.price() != null) {
                return next.level() > 0 || !next.bare();
            }
        }
        return false;
    }

    static PriceLine find(String line) {
        List<Price> prices = all(line);
        Matcher tax = WITH_TAX.matcher(line);
        int from = tax.find() ? tax.start() : 0;
        if (halves(line, prices)) { // „1 ración 8,50 € // media ración 5,50 €“: Die ganze Portion kann auch vorn stehen
            return prices.stream().max(Comparator.comparing(Price::amount)).map(p -> new PriceLine(line, p.amount(), p.currency())).orElseThrow();
        }
        return prices.stream().filter(p -> p.start() >= from).findFirst().or(() -> prices.stream().findFirst())
                .map(p -> new PriceLine(line, p.amount(), p.currency())).orElse(null);
    }

    /** Ob die Zeile Preise für die halbe und die ganze Portion nennt: „media 10 € / ración 19 €“, „8 € (½ ración) · 14 €“. */
    private static boolean halves(String line, List<Price> prices) {
        if (prices.size() < 2) {
            return false;
        }
        List<String> labels = IntStream.range(0, prices.size()).mapToObj(i -> line.substring(i == 0 ? 0 : prices.get(i - 1).end(), prices.get(i).start())).toList();
        return HALF_AFTER.matcher(labels.get(1)).find() || HALF_BEFORE.matcher(labels.getFirst()).find()
                || labels.stream().anyMatch(l -> LESS.matcher(l).find()) && labels.stream().anyMatch(l -> !LESS.matcher(l).find() && WHOLE.matcher(l).find());
    }

    static String name(String line) {
        List<Price> prices = all(line);
        // „Pasta 14,50 € für zwei“: Der Name steht davor, was nach dem Preis kommt, ist Beschreibung
        String front = prices.isEmpty() ? line : HALF_BEFORE.matcher(OFFERED.matcher(line.substring(0, prices.get(0).start())).replaceAll(" ")).replaceAll("");
        front = HALF_FRONT.matcher(ENTIRE_PORTION.matcher(front).replaceAll("")).replaceAll("");
        if (halves(line, prices)) {
            front = WHOLE.matcher(LESS.matcher(front).replaceAll("")).replaceAll("");
        }
        StringBuilder rest = new StringBuilder(named(front) ? front : line);
        for (int i = prices.size() - 1; i >= 0 && !named(front); i--) {
            rest.replace(prices.get(i).start(), prices.get(i).end(), " ");
        }
        String name = NO_NAME_ASIAN.matcher(rest).replaceAll(" ").replaceAll("[（(][\\s〜～~]*[）)]|\\.{3,}|…{2,}", " ").replaceAll("\\s+", " ");
        if (name.chars().filter(c -> c == '"').count() % 2 == 1) {
            name = name.replace('"', ' '); // „"Cogote" de pescada“ bleibt, ein einzelnes Zeichen nicht
        }
        name = OTHER_SIZE.matcher(EDGES.matcher(UNCLOSED.matcher(name).replaceAll(" ").replaceAll(" +", " ")).replaceAll("").trim()).replaceAll("");
        return PRICE_WORD.matcher(BADGE.matcher(name).replaceAll("").trim()).replaceAll("");
    }

    private static String unit(String line, BigDecimal amount) {
        List<Price> prices = all(line);
        String measure = prices.stream().filter(p -> p.amount().compareTo(amount) == 0).map(p -> measure(line.substring(p.end()))).findFirst().orElse("");
        return measure.isEmpty() && prices.size() == 1 && half(line, prices.getFirst()) ? "halbe Portion" : measure;
    }

    /** „½ ración de queso 8 €“, „8 € / Media“, „Mix (media 24 €)“ */
    private static boolean half(String line, Price price) {
        return !OFFERED.matcher(line).find() && (HALF_PORTION.matcher(line).find() || HALF_FRONT.matcher(line).find()
                || HALF_BEFORE.matcher(line.substring(0, price.start())).find() || HALF_AFTER.matcher(line.substring(price.end())).find());
    }

    /** Wofür ein Preis gilt, nach dem Text dahinter: „ / copa“ → „pro Glas“; sonst leer. */
    private static String measure(String after) {
        return UNITS.entrySet().stream().filter(u -> u.getValue().matcher(after).find()).map(Map.Entry::getKey).findFirst().orElse("");
    }

    /** Ob ein Gericht nach Gewicht verkauft wird: Sein Preis sagt nichts darüber, was ein Essen kostet. */
    static boolean byWeight(String shown) {
        return BY_WEIGHT.matcher(shown).find();
    }

    /**
     * Alle Preise einer Zeile. Ob die Währung davor oder dahinter steht, entscheidet die Schreibweise mit mehr Treffern:
     * „312,40 EUR 86,20 EUR“ sind zwei Preise mit der Währung dahinter, nicht „EUR 86,20“.
     */
    public static List<Price> all(String line) {
        List<Price> before = matches(line, BEFORE, 2, 3, 1);
        List<Price> after = matches(line, AFTER, 1, 2, 3);
        if (before.size() != after.size()) {
            return before.size() > after.size() ? before : after;
        }
        if (after.isEmpty()) {
            return after;
        }
        // „Pasta 14,50 € 2 Personen“: Der Betrag mit Nachkommastellen ist der Preis; „13 € Toast, add salmon: €5“: der erste
        Price front = after.getFirst();
        Price back = before.getFirst();
        boolean cents = front.amount().scale() > 0 && back.amount().scale() == 0;
        return cents || front.end() < back.start() || quantity(line, front, back) ? after : before;
    }

    /** „21€ 250 g“, „17 € 4 uds.“: Hinter dem Preis steht eine Menge; bei „Barolo 2016 €45“ dagegen der Preis. */
    private static boolean quantity(String line, Price front, Price back) {
        boolean own = front.start() < back.start() && !Character.isWhitespace(line.charAt(back.start() - 1)) && Character.isWhitespace(line.charAt(front.end()));
        return back.amount().scale() == 0 && (own || QUANTITY.matcher(line.substring(back.end())).find());
    }

    private static List<Price> matches(String line, Pattern pattern, int whole, int fraction, int symbol) {
        List<Price> result = new ArrayList<>();
        Matcher m = pattern.matcher(line);
        while (m.find()) {
            String currency = currency(m.group(symbol));
            BigDecimal amount = amount(m.group(whole), m.group(fraction), currency);
            // „supplément saumon +5 €“ ist ein Aufpreis, „半玉：−￥100“ ein Abzug
            if (amount != null && !SIGN.matcher(line.substring(0, m.start())).find()) {
                result.add(new Price(amount, currency, m.start(), m.end()));
            }
        }
        return result;
    }

    /** Ob neben den Preisen noch etwas steht, das ein Gericht benennen kann. */
    static boolean named(String line) {
        StringBuilder rest = new StringBuilder(line);
        List<Price> prices = all(line);
        for (int i = prices.size() - 1; i >= 0; i--) {
            rest.replace(prices.get(i).start(), prices.get(i).end(), " ");
        }
        if (ONLY_SIZE.matcher(rest).matches()) {
            return false;
        }
        String words = NO_NAME.matcher(rest).replaceAll(" ");
        return words.codePoints().filter(Character::isLetter).count() >= 3 || ASIAN.matcher(words).results().count() >= 2;
    }

    /** Auf ganze Wörter gekürzt. */
    static String clip(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int space = text.lastIndexOf(' ', max);
        return text.substring(0, space > max / 2 ? space : max).trim() + "…";
    }

    private static BigDecimal amount(String whole, String fraction, String currency) {
        if (currency == null) {
            return null;
        }
        String digits;
        if (NO_DECIMALS.contains(currency)) {
            digits = whole.replaceAll("[.,  ]", "");
        } else {
            digits = whole.replaceAll("[.,  ](?=\\d{3}(\\D|$))", "");
            if (fraction != null && fraction.matches("\\d{1,2}")) {
                digits += "." + (fraction.length() == 1 ? fraction + "0" : fraction);
            }
        }
        try {
            BigDecimal amount = new BigDecimal(digits);
            return amount.signum() > 0 ? amount : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String currency(String symbol) {
        return switch (symbol.toUpperCase(Locale.ROOT)) {
            case "€", "EUR", "EURO", "EUROS" -> "EUR";
            case "$", "USD", "US$" -> "USD";
            case "£", "GBP" -> "GBP";
            case "¥", "￥", "円", "JPY", "YEN" -> "JPY";
            case "CHF", "FR.", "SFR." -> "CHF";
            case "₩", "KRW" -> "KRW";
            case "฿", "THB", "BAHT" -> "THB";
            case "KČ", "CZK" -> "CZK";
            case "ZŁ", "PLN" -> "PLN";
            case "SEK" -> "SEK";
            case "NOK" -> "NOK";
            case "DKK" -> "DKK";
            case "₫", "VND" -> "VND";
            case "RP", "IDR" -> "IDR";
            case "R$", "BRL" -> "BRL";
            case "AED" -> "AED";
            case "MAD" -> "MAD";
            case "TL", "₺", "TRY" -> "TRY";
            default -> null; // „kr“ ist mehrdeutig (SEK, NOK, DKK, ISK) – lieber kein Preis als ein falscher
        };
    }

    /** Die häufigste Währung der Zeilen; Zeilen in anderen Währungen fallen bei der Kategorie weg. */
    public static String mainCurrency(List<PriceLine> lines) {
        return lines.stream()
                .collect(Collectors.groupingBy(PriceLine::currency, Collectors.counting()))
                .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }
}
