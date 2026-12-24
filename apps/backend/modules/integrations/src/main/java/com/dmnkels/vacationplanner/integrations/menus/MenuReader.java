package com.dmnkels.vacationplanner.integrations.menus;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Sucht auf der Website eines Restaurants die Speisekarte und liest sie als Text (#116): erst die Startseite, dann
 * bis zu drei Links, deren Text oder Adresse nach Karte klingt (auch PDFs). Bilder bleiben außen vor (keine OCR).
 */
@Component
public class MenuReader {

    /** Ergebnis: Status wie in der Tabelle, Link zur gefundenen Karte und die Zeilen mit Preisen. */
    public record Result(String status, String menuUrl, List<MenuPrices.PriceLine> lines) {
    }

    static final List<String> KEYWORDS = List.of(
            "speisekarte", "karte", "menu", "menü", "carte", "menú", "carta", "menukaart", "kaart", "cardápio",
            "jídelní", "メニュー", "お品書き", "菜单", "메뉴", "เมนู");
    private static final int MAX_CANDIDATES = 3;
    private static final int MAX_PDF_PAGES = 10;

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
        try {
            SafeWeb.Page home = web.get(start);
            List<MenuPrices.PriceLine> lines = MenuPrices.extract(text(home));
            if (lines.size() >= PriceLevel.MIN_PRICES) {
                return new Result("OK", home.uri().toString(), lines);
            }
            if (!isHtml(home)) {
                return new Result("NO_MENU", null, List.of());
            }
            Document doc = Jsoup.parse(new String(home.body(), StandardCharsets.UTF_8), home.uri().toString());
            List<MenuPrices.PriceLine> best = List.of();
            String bestUrl = null;
            for (URI candidate : candidates(doc)) {
                try {
                    SafeWeb.Page page = web.get(candidate);
                    List<MenuPrices.PriceLine> found = MenuPrices.extract(text(page));
                    if (found.size() > best.size()) {
                        best = found;
                        bestUrl = page.uri().toString();
                    }
                    if (found.size() >= PriceLevel.MIN_PRICES) {
                        break;
                    }
                } catch (SafeWeb.BlockedException e) {
                    // eine Unterseite gesperrt: die nächste versuchen
                } catch (IOException e) {
                    // Unterseite kaputt: die nächste versuchen
                }
            }
            if (bestUrl == null) {
                return new Result("NO_MENU", null, List.of());
            }
            return new Result(best.size() >= PriceLevel.MIN_PRICES ? "OK" : "NO_PRICES", bestUrl, best);
        } catch (SafeWeb.BlockedException e) {
            return new Result("BLOCKED", null, List.of());
        } catch (IOException | RuntimeException e) {
            return new Result("ERROR", null, List.of());
        }
    }

    /** Links, die nach Speisekarte klingen; PDFs zuerst, höchstens {@value #MAX_CANDIDATES}. */
    static List<URI> candidates(Document doc) {
        Set<String> pdfs = new LinkedHashSet<>();
        Set<String> pages = new LinkedHashSet<>();
        for (Element a : doc.select("a[href]")) {
            String href = a.absUrl("href");
            if (href.isEmpty() || !(href.startsWith("http://") || href.startsWith("https://"))) {
                continue;
            }
            String haystack = (a.text() + " " + href).toLowerCase(Locale.ROOT);
            if (KEYWORDS.stream().noneMatch(haystack::contains)) {
                continue;
            }
            String clean = href.replaceAll("#.*$", "");
            (clean.toLowerCase(Locale.ROOT).endsWith(".pdf") ? pdfs : pages).add(clean);
        }
        List<URI> result = new ArrayList<>();
        for (String url : concat(pdfs, pages)) {
            try {
                result.add(URI.create(url));
            } catch (IllegalArgumentException ignored) {
                // kaputter Link
            }
            if (result.size() >= MAX_CANDIDATES) {
                break;
            }
        }
        return result;
    }

    private static List<String> concat(Set<String> a, Set<String> b) {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    static boolean isHtml(SafeWeb.Page page) {
        return page.contentType().contains("html") || page.contentType().isEmpty();
    }

    /** Klartext mit einer Zeile je Absatz, Listenpunkt oder Tabellenzeile; PDFs über PDFBox. */
    static String text(SafeWeb.Page page) throws IOException {
        boolean pdf = page.contentType().contains("pdf") || page.uri().getPath() != null
                && page.uri().getPath().toLowerCase(Locale.ROOT).endsWith(".pdf");
        if (pdf) {
            try (PDDocument document = Loader.loadPDF(page.body())) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setEndPage(Math.min(MAX_PDF_PAGES, document.getNumberOfPages()));
                return stripper.getText(document);
            }
        }
        if (!isHtml(page)) {
            return "";
        }
        return htmlText(new String(page.body(), StandardCharsets.UTF_8));
    }

    static String htmlText(String html) {
        Document doc = Jsoup.parse(html);
        doc.select("script,style,noscript,svg,nav,footer").remove();
        joinNameAndPrice(doc);
        for (Element e : doc.select("br,p,li,tr,div,h1,h2,h3,h4,h5,h6,dd,dt,section,article")) {
            e.appendText("\n");
        }
        for (Element e : doc.select("td,th")) {
            e.appendText(" ");
        }
        return doc.body() == null ? "" : doc.body().wholeText();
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
            String text = MenuPrices.clip(box.text(), MenuPrices.MAX_NAME);
            box.text(MenuPrices.all(text).isEmpty() ? text + " " + price : text);
        }
    }
}
