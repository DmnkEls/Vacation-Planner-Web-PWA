package com.dmnkels.vacationplanner.integrations.menus;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sucht auf der Website eines Restaurants die Speisekarte und liest sie als Text (#116): erst die Startseite, dann die
 * Links, die am ehesten nach Karte klingen – auch über eine Zwischenseite und als PDF. Bilder bleiben außen vor (keine
 * OCR). Gehört die Adresse inzwischen jemand anderem, gibt es keine Karte.
 */
@Component
public class MenuReader {

    /** Ergebnis: Status wie in der Tabelle, Link zur gefundenen Karte und die Zeilen mit Preisen. */
    public record Result(String status, String menuUrl, List<MenuPrices.PriceLine> lines) {
    }

    /** Ein Link mit Punkten; mehr Punkte = eher die Speisekarte. */
    record Link(URI uri, int score) {
    }

    /** Bei gleichen Punkten die kürzere Adresse: „/menu/“ vor „/menu/kids/“. */
    private static final Comparator<Link> BEST_FIRST = Comparator.comparingInt(Link::score).reversed().thenComparingInt(l -> l.uri().toString().length());

    static final int MAX_FETCHES = 6;
    /** So viele Preise reichen, um nicht weiterzusuchen; darunter könnte eine andere Seite die ganze Karte haben. */
    static final int ENOUGH = 15;

    /** „Speisekarte“ als eigenes Wort; „Landkarte“, „nav-menus“ oder „a la carta“ in einer Mediathek zählen nicht. */
    private static final Pattern MENU = Pattern.compile("(?iU)(?<!\\p{L})(menus?|menü(?:karte)?|menús?|cartas?|cartes?|karte|speisen?|speiseplan|"
            + "(?:speise|getränke|wein|mittags|abend|tages|wochen|saison|dessert)karte|food ?menu|menukaart|kaart|cardápio|cardapio|ementa|"
            + "listino|jídelní|jedálny|étlap|jadłospis|meny|spisekort|μενού|κατάλογος|меню)(?!\\p{L})|メニュー|お品書き|献立|菜单|菜單|메뉴|เมนู|תפריט|قائمة الطعام");
    private static final Pattern FOOD = Pattern.compile("(?iU)(?<!\\p{L})(comidas?|platos|tapas|food|dishes|dinner|lunch|essen|küche|cuisine|cucina|piatti|pratos)(?!\\p{L})|フード|ランチ|ディナー|料理");
    private static final Pattern NO_MENU = Pattern.compile("(?iU)(?<!\\p{L})(wp admin|wp login|login|admin|press|presse|prensa|news|noticias|blog|gift|gutschein\\p{L}*|regalo|cadeau|"
            + "al[eé]rgenos?|allergen[es]?|allergy|nutrition\\p{L}*|nährwert\\p{L}*|jobs?|karriere|career|empleo|cookies?|privacy|impressum|sitemap|"
            + "kreditkarte|landkarte|anfahrt)(?!\\p{L})|プレス|ニュース|アレル|栄養");
    private static final Pattern DRINKS = Pattern.compile("(?iU)(?<!\\p{L})(vinos?|wine|weinkarte|getränkekarte|bebidas|drinks?|cócteles|cocktails?|vini|vins|bar)(?!\\p{L})|ドリンク|ワイン");
    private static final Pattern GERMAN = Pattern.compile("(?iU)(?<!\\p{L})(de|deu|ger|deutsch|alemán|aleman|german|speisekarte)(?!\\p{L})");
    private static final Set<String> NO_HOST = Set.of("facebook", "instagram", "twitter", "x", "youtube", "tiktok", "tripadvisor", "google", "pinterest", "linkedin", "whatsapp");
    /** Wörter gekaperter Adressen: Glücksspiel statt Küche. Drei verschiedene davon stehen auf keiner Speisekarte. */
    private static final Pattern GAMBLING = Pattern.compile("(?iU)(?<!\\p{L})(casinos?|slots?|tragaperras|apuestas|ruleta|roulette|jackpot|blackjack|giros gratis|free spins|freispiele|sportwetten|"
            + "betting|bono de bienvenida|kyc|togel|gacor|maxwin|judi|scatter|rtp|criptomonedas)(?!\\p{L})");
    private static final Pattern CHARSET = Pattern.compile("charset=\"?([\\w-]+)");
    private static final Pattern EURO_LAND = Pattern.compile("(?i).*\\.(es|pt|it|fr|de|at|be|nl|lu|ie|fi|gr|cy|mt|si|sk|hr|ee|lv|lt|cat|gal|eus)");
    /** Zweite Ebene vor einer Länderendung („co.uk“, „com.es“): kein Name. */
    private static final Set<String> SECOND_LEVEL = Set.of("co", "com", "ne", "or", "org", "net", "go", "gob", "ac", "edu");

    private final SafeWeb web;

    public MenuReader(SafeWeb web) {
        this.web = web;
    }

    public Result read(String website) throws InterruptedException {
        URI start;
        try {
            start = URI.create(website.trim());
        } catch (IllegalArgumentException e) {
            return new Result("ERROR", null, List.of());
        }
        SafeWeb.Page home = null;
        boolean blocked = false;
        for (URI entry : entries(start)) {
            try {
                home = web.get(entry);
                break;
            } catch (SafeWeb.BlockedException e) {
                blocked = true;
            } catch (IOException | RuntimeException e) {
                // veraltete Unterseite oder Zertifikat nur für „www.“: nächste Schreibweise
            }
        }
        if (home == null) {
            return new Result(blocked ? "BLOCKED" : "ERROR", null, List.of());
        }
        return sameOwner(start.getHost(), home.uri().getHost()) ? search(home) : new Result("NO_MENU", null, List.of());
    }

    private Result search(SafeWeb.Page home) throws InterruptedException {
        Map<String, Link> open = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        Result best = new Result("NO_MENU", null, List.of());
        String symbol = symbol(home);
        SafeWeb.Page page = home;
        for (int fetches = 1; ; fetches++) {
            if (page != null) {
                seen.add(page.uri().toString());
                String text = "";
                Document doc = isHtml(page) ? document(page) : null;
                try {
                    text = doc == null ? text(page, symbol) : htmlText(doc.clone(), symbol);
                } catch (IOException | RuntimeException e) {
                    // beschädigte Datei: wie eine Seite ohne Karte
                }
                if (hijacked(text)) {
                    return new Result("NO_MENU", null, List.of());
                }
                List<MenuPrices.PriceLine> lines = MenuPrices.extract(text);
                if (lines.size() >= PriceLevel.MIN_PRICES && lines.size() > best.lines().size()) {
                    best = new Result("OK", page.uri().toString(), lines);
                } else if (page != home && (best.menuUrl() == null || best.menuUrl().contains("#"))) {
                    best = new Result("NO_PRICES", page.uri().toString(), List.of()); // der beste Link zählt, auch ohne Preise
                }
                if (lines.size() >= ENOUGH) {
                    return best;
                }
                if (best.menuUrl() == null && doc != null) {
                    best = new Result(anchor(doc) == null ? "NO_MENU" : "NO_PRICES", anchor(doc), List.of());
                }
                if (doc != null) {
                    links(doc, page != home).forEach(l -> open.merge(l.uri().toString(), l, (a, b) -> a.score() >= b.score() ? a : b));
                }
            }
            open.keySet().removeAll(seen);
            Link next = open.values().stream().min(BEST_FIRST).orElse(null);
            if (next == null || fetches >= MAX_FETCHES) {
                return best;
            }
            seen.add(next.uri().toString());
            try {
                page = web.get(next.uri());
            } catch (IOException | RuntimeException e) {
                page = null; // Unterseite gesperrt oder kaputt: die nächste versuchen
            }
        }
    }

    /** Speisekarte als Abschnitt derselben Seite („#carta“): wenigstens dorthin verlinken, wenn keine Preise zu finden sind. */
    private static String anchor(Document doc) {
        return doc.select("a[href~=#[\\p{L}\\d_-]{3,}$]").stream().filter(a -> MENU.matcher(label(a)).find()).map(a -> a.absUrl("href"))
                .filter(u -> u.replaceAll("#.*$", "").equals(doc.location().replaceAll("#.*$", ""))).findFirst().orElse(null);
    }

    /** Währung einer Website, deren Karte nur Zahlen nennt: aus dem Text der Startseite, sonst aus der Länderendung. */
    static String symbol(SafeWeb.Page home) {
        String text = isHtml(home) ? document(home).text() : "";
        String host = home.uri().getHost();
        return text.contains("€") || EURO_LAND.matcher(host).matches() ? "€" : text.contains("£") || host.endsWith(".uk") ? "£" : host.endsWith(".ch") ? "CHF" : null;
    }

    /** Die Adresse, wie sie eingetragen ist, dann dieselbe mit bzw. ohne „www.“, dann jeweils die Startseite. */
    static List<URI> entries(URI start) {
        Set<URI> result = new LinkedHashSet<>(List.of(start));
        String host = start.getHost();
        if (host != null) {
            String other = host.startsWith("www.") ? host.substring(4) : "www." + host;
            String path = (start.getRawPath() == null ? "" : start.getRawPath()) + (start.getRawQuery() == null ? "" : "?" + start.getRawQuery());
            result.add(URI.create(start.getScheme() + "://" + host + "/"));
            result.add(URI.create(start.getScheme() + "://" + other + path));
            result.add(URI.create(start.getScheme() + "://" + other + "/"));
        }
        return List.copyOf(result);
    }

    /** Ob zwei Adressen einen Namensteil teilen. Eine Weiterleitung ganz woanders hin heißt: Die Adresse hat den Besitzer gewechselt. */
    static boolean sameOwner(String asked, String reached) {
        if (asked == null || reached == null) {
            return false;
        }
        String a = name(asked);
        String b = name(reached);
        for (int i = 0; i + 4 <= a.length(); i++) {
            if (b.contains(a.substring(i, i + 4))) {
                return true;
            }
        }
        return a.equals(b);
    }

    private static String name(String host) {
        List<String> labels = new ArrayList<>(List.of(host.toLowerCase(Locale.ROOT).split("\\.")));
        labels.remove(labels.size() - 1);
        if (labels.size() > 1 && SECOND_LEVEL.contains(labels.get(labels.size() - 1))) {
            labels.remove(labels.size() - 1);
        }
        labels.remove("www");
        return String.join("", labels).replaceAll("[^\\p{L}\\d]", "");
    }

    static boolean hijacked(String text) {
        return GAMBLING.matcher(text).results().map(m -> m.group().toLowerCase(Locale.ROOT).replaceAll("s$", "")).distinct().count() >= 3;
    }

    /**
     * Links, die nach Speisekarte klingen, die besten zuerst. {@code menuPage}: Auf einer Kartenseite zählt jedes PDF,
     * auch wenn sein Name nichts verrät.
     */
    static List<Link> links(Document doc, boolean menuPage) {
        Map<String, Link> result = new LinkedHashMap<>();
        for (Element e : doc.getAllElements()) {
            for (Attribute attribute : e.attributes()) {
                boolean anchor = e.nameIs("a") && attribute.getKey().equals("href");
                boolean pdf = attribute.getValue().toLowerCase(Locale.ROOT).matches("[^\\s\"'<>]+\\.pdf(\\?[^\\s\"'<>]*)?");
                if (!anchor && !pdf) {
                    continue;
                }
                try {
                    URI uri = URI.create(e.absUrl(attribute.getKey()).replaceAll("#.*$", ""));
                    int score = score(label(e), uri, doc.location(), pdf, menuPage);
                    if (score > 0) {
                        result.merge(uri.toString(), new Link(uri, score), (a, b) -> a.score() >= b.score() ? a : b);
                    }
                } catch (IllegalArgumentException ex) {
                    // kaputter Link
                }
            }
        }
        return result.values().stream().sorted(BEST_FIRST).toList();
    }

    private static String label(Element e) {
        String alt = e.select("img[alt]").eachAttr("alt").stream().findFirst().orElse("");
        return (e.text() + " " + e.attr("title") + " " + e.attr("aria-label") + " " + alt).trim();
    }

    private static int score(String text, URI uri, String base, boolean pdf, boolean menuPage) {
        if (uri.getHost() == null || !("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))) {
            return 0;
        }
        String path = words(uri);
        boolean named = MENU.matcher(text).find();
        boolean home = sameOwner(URI.create(base).getHost(), uri.getHost());
        if (NO_MENU.matcher(text + " " + path).find() || !home && (!named || NO_HOST.contains(name(uri.getHost())))) {
            return 0;
        }
        int score = (named ? 4 : 0) + (MENU.matcher(path).find() ? 3 : 0) + (FOOD.matcher(text + " " + path).find() ? 1 : 0);
        if (score == 0 && !(pdf && menuPage)) {
            return 0;
        }
        return score + (pdf ? 4 : 0) + (GERMAN.matcher(text + " " + path).find() ? 2 : 0) + (home ? 1 : 0)
                - (DRINKS.matcher(text + " " + path).find() ? 3 : 0);
    }

    /** Unterdomain, Pfad und Abfrage als Wörter: „carta.lokal.es/docs/Carta-2026.pdf“ → „carta docs carta pdf“. */
    private static String words(URI uri) {
        String host = uri.getHost().replaceFirst("^www\\.", "");
        String sub = host.split("\\.").length > 2 ? host.substring(0, host.indexOf('.')) : "";
        String path = (uri.getRawPath() == null ? "" : uri.getRawPath()) + " " + (uri.getRawQuery() == null ? "" : uri.getRawQuery());
        try {
            path = URLDecoder.decode(path, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            // kein gültiges Prozentzeichen: so nehmen, wie es ist
        }
        return (sub + " " + path).replaceAll("[^\\p{L}]+", " ").trim();
    }

    static boolean isHtml(SafeWeb.Page page) {
        return page.contentType().contains("html") || page.contentType().isEmpty();
    }

    /** Zeichensatz aus der Antwort, sonst aus der Seite selbst (Meta-Angabe), sonst UTF-8. */
    static Document document(SafeWeb.Page page) {
        Matcher m = CHARSET.matcher(page.contentType());
        String charset = null;
        if (m.find()) {
            try {
                charset = Charset.forName(m.group(1)).name();
            } catch (IllegalArgumentException e) {
                // unbekannter Zeichensatz: jsoup sucht selbst
            }
        }
        try {
            return Jsoup.parse(new ByteArrayInputStream(page.body()), charset, page.uri().toString());
        } catch (IOException e) {
            return Jsoup.parse(new String(page.body(), StandardCharsets.UTF_8), page.uri().toString());
        }
    }

    /** Klartext mit einer Zeile je Absatz, Listenpunkt oder Tabellenzeile; PDFs über {@link PdfMenu}. */
    static String text(SafeWeb.Page page, String symbol) throws IOException {
        boolean pdf = page.contentType().contains("pdf") || page.uri().getPath() != null
                && page.uri().getPath().toLowerCase(Locale.ROOT).endsWith(".pdf");
        return pdf ? PdfMenu.text(page.body(), symbol) : isHtml(page) ? htmlText(document(page), symbol) : "";
    }

    static String htmlText(String html) {
        return htmlText(Jsoup.parse(html), null);
    }

    private static String htmlText(Document doc, String symbol) {
        doc.select("script,style,noscript,svg,nav,footer").remove();
        separate(doc);
        addCurrency(doc, symbol);
        joinNameAndPrice(doc);
        doc.select("h1,h2,h3,h4,h5,h6").stream().filter(Element::hasText)
                .forEach(e -> e.prependText("\n" + MenuPrices.HEADING + e.normalName().charAt(1)));
        for (Element e : doc.select("br,p,li,tr,div,h1,h2,h3,h4,h5,h6,dd,dt,section,article")) {
            e.appendText("\n");
        }
        for (Element e : doc.select("td,th")) {
            e.appendText(" ");
        }
        // „<h5>⏎   Nachos</h5>“: Marke und Name gehören in eine Zeile
        return doc.body() == null ? "" : doc.body().wholeText().replaceAll("(" + MenuPrices.HEADING + "\\d)\\s+", "$1");
    }

    /** „Os à moelle<em lang="en">Bone marrow</em>“ sind zwei Texte, nicht „moelleBone“. */
    private static void separate(Document doc) {
        for (Element e : doc.select("span,em,i,small,strong,b,a")) {
            if (e.previousSibling() instanceof TextNode t && !t.isBlank() || e.previousSibling() instanceof Element) {
                e.prependText(e.hasAttr("lang") ? MenuPrices.DESCRIPTION : " ");
            }
        }
    }

    /** Viele Karten nennen nur Zahlen. Bei genügend Zahlen am Zeilenende bekommt jede die Währung des Landes. */
    private static void addCurrency(Document doc, String symbol) {
        if (symbol == null || doc.body() == null || MenuPrices.all(doc.text()).size() >= PriceLevel.MIN_PRICES) {
            return;
        }
        List<TextNode> numbers = new ArrayList<>();
        doc.body().traverse((node, depth) -> {
            if (node instanceof TextNode t && MenuPrices.PLAIN.matcher(t.text().stripTrailing()).find()) {
                numbers.add(t);
            }
        });
        if (numbers.size() >= MenuPrices.MIN_PLAIN) {
            numbers.forEach(t -> t.text(t.text().stripTrailing() + " " + symbol));
        }
    }

    /**
     * Name und Preis stehen oft in eigenen Kästen. Der kleinste Kasten mit einem Namen und genau diesem einen Preis wird
     * eine Zeile. Enthält er mehrere Preise (Größen, flache Listen), entscheidet {@link MenuPrices#extract} nach der Reihenfolge.
     */
    private static void joinNameAndPrice(Document doc) {
        List<Element> prices = doc.getAllElements().stream().filter(e -> {
            String own = e.ownText();
            return !own.isEmpty() && own.length() <= 40 && MenuPrices.all(own).size() == 1 && !MenuPrices.named(own);
        }).toList();
        // zuerst alle vom Nachbarn trennen: „<i>M</i><b>¥610</b>“ wäre sonst „M¥610“ und zählte nicht als Preis
        prices.forEach(e -> e.prependText(" ").appendText(" "));
        for (Element e : prices) {
            String price = e.ownText();
            Element box = e;
            while (box != null && !MenuPrices.named(box.text())) {
                box = box.parent();
            }
            if (box == null || box == doc.body() || MenuPrices.all(box.text()).size() != 1) {
                continue;
            }
            Element title = box.selectFirst("h1,h2,h3,h4,h5,h6");
            box.select("li:has(+ li)").stream().filter(li -> MenuPrices.named(li.text()) && li.text().matches(".*[\\p{L}\\d]")).forEach(li -> li.appendText(","));
            String text = box.text();
            if (title != null && !title.text().isBlank() && text.startsWith(title.text()) && text.length() > title.text().length()
                    && MenuPrices.named(text.substring(title.text().length()))) {
                text = title.text() + MenuPrices.DESCRIPTION + text.substring(title.text().length()).trim();
            }
            Element term = box.closest("dd") == null ? null : box.closest("dd").previousElementSibling();
            if (term != null && term.nameIs("dt") && MenuPrices.named(term.text()) && MenuPrices.all(term.text()).isEmpty()) {
                text = term.text() + MenuPrices.DESCRIPTION + text;
                term.remove();
            }
            text = MenuPrices.clip(text, MenuPrices.MAX_NAME);
            box.text(MenuPrices.all(text).isEmpty() ? text + " " + price : text);
        }
    }
}
