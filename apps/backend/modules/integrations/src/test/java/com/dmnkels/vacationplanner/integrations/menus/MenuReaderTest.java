package com.dmnkels.vacationplanner.integrations.menus;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Kartensuche (#116) auf nachgebauten Websites: Zwischenseiten, PDFs, umgezogene und gekaperte Adressen. */
class MenuReaderTest {

    static final String PRICES = "<p>Pollo asado 9,50 €</p><p>Tortilla 6,00 €</p><p>Ensalada 7,00 €</p><p>Croquetas 8,00 €</p><p>Flan 4,00 €</p><p>Agua 2,00 €</p>";

    /** Seiten nach Adresse; {@code moved} leitet um. Merkt sich die Abrufe. */
    static final class FakeWeb extends SafeWeb {
        final Map<String, Page> pages = new LinkedHashMap<>();
        final List<String> fetched = new ArrayList<>();

        FakeWeb() {
            super("test");
        }

        FakeWeb html(String uri, String body) {
            return moved(uri, uri, body);
        }

        FakeWeb moved(String from, String to, String body) {
            pages.put(from, new Page(URI.create(to), "text/html;charset=utf-8", ("<html><body>" + body + "</body></html>").getBytes(StandardCharsets.UTF_8)));
            return this;
        }

        @Override public Page get(URI uri) throws IOException {
            fetched.add(uri.toString());
            Page page = pages.get(uri.toString());
            if (page == null) {
                throw new IOException("404");
            }
            return page;
        }
    }

    static MenuReader.Result read(FakeWeb web, String start) throws Exception {
        return new MenuReader(web).read(start);
    }

    @Test
    void gehtUeberEineZwischenseiteZumPdf() throws Exception {
        FakeWeb web = new FakeWeb().html("https://casa.example/", "<a href='/nuestra-carta'>Carta</a><a href='/contacto'>Contacto</a>")
                .html("https://casa.example/nuestra-carta", "<h1>Carta</h1><a href='/files/doc1.pdf'>Descargar</a>");
        web.pages.put("https://casa.example/files/doc1.pdf", new SafeWeb.Page(URI.create("https://casa.example/files/doc1.pdf"), "application/pdf",
                pdf("Entrantes", "Tortilla .......... 6,00 EUR", "Croquetas ........ 8,00 EUR", "Segundos", "Pollo asado ....... 9,50 EUR", "Bacalao ......... 14,00 EUR", "Pulpo ......... 16,00 EUR", "Merluza ......... 15,00 EUR")));

        MenuReader.Result result = read(web, "https://casa.example/");
        assertThat(result.status()).isEqualTo("OK");
        assertThat(result.menuUrl()).isEqualTo("https://casa.example/files/doc1.pdf");
        assertThat(result.lines()).extracting(l -> l.section() + " " + l.name() + " " + l.amount()).startsWith("Vorspeise Tortilla 6.00").endsWith("Hauptgericht Merluza 15.00");
        assertThat(web.fetched).doesNotContain("https://casa.example/contacto");
    }

    /** Zwei von 22 echten Adressen gehörten inzwischen einem Online-Casino, eines davon mit Preisen und Bonusangeboten. */
    @Test
    void gekaperteUndUmgezogeneAdressenHabenKeineKarte() throws Exception {
        assertThat(read(new FakeWeb().html("https://casa.example/", "Casino online con slots, ruleta y giros gratis" + PRICES), "https://casa.example/").status()).isEqualTo("NO_MENU");
        assertThat(read(new FakeWeb().moved("https://casa.example/", "https://werbung.test/", PRICES), "https://casa.example/").status()).isEqualTo("NO_MENU");
        assertThat(read(new FakeWeb().moved("https://casa.example/", "https://www.casa-lola.test/", PRICES), "https://casa.example/").status()).isEqualTo("OK");
        assertThat(MenuReader.hijacked("Casino-Bar mit Roulette-Tisch")).as("zwei Wörter reichen nicht").isFalse();
    }

    @Test
    void versuchtVeralteteAdressenOhneUnterseiteUndMitWww() throws Exception {
        FakeWeb web = new FakeWeb().html("https://www.casa.example/", PRICES);
        assertThat(read(web, "https://casa.example/alt/index.php?id=3").status()).isEqualTo("OK");
        assertThat(web.fetched).containsExactly("https://casa.example/alt/index.php?id=3", "https://casa.example/",
                "https://www.casa.example/alt/index.php?id=3", "https://www.casa.example/");
        assertThat(read(new FakeWeb(), "https://casa.example/").status()).isEqualTo("ERROR");
    }

    @Test
    void karteOhnePreiseWirdVerlinkt() throws Exception {
        FakeWeb web = new FakeWeb().html("https://casa.example/", "<a href='/menu/kids'>Menu kids</a><a href='/menu'>Menu</a>")
                .html("https://casa.example/menu", "<h1>Menu</h1><p>Pollo asado</p>").html("https://casa.example/menu/kids", "<p>Pasta</p>");
        MenuReader.Result result = read(web, "https://casa.example/");
        assertThat(result.status()).isEqualTo("NO_PRICES");
        assertThat(result.menuUrl()).isEqualTo("https://casa.example/menu");
    }

    @Test
    void keineKarteNurWegenDesNamens() {
        String page = """
                <a href="/blog/a-la-carta">Blog</a><a href="/alergenos.pdf">Carta de alérgenos</a><a href="https://facebook.com/menu">Menu</a>
                <a href="/anfahrt/landkarte">Landkarte</a><a href="/carta-de-vinos">Carta de vinos</a><a href="/carta">Carta</a><a href="/karte-de">Speisekarte (deutsch)</a>""";
        assertThat(MenuReader.links(org.jsoup.Jsoup.parse(page, "https://casa.example/"), false)).extracting(l -> l.uri().getPath())
                .containsExactly("/karte-de", "/carta", "/carta-de-vinos");
    }

    @Test
    void liestAlteZeichensaetze() throws Exception {
        byte[] body = "<html><head><meta charset='Shift_JIS'></head><body><p>ラーメン 980円</p></body></html>".getBytes("Shift_JIS");
        String text = MenuReader.text(new SafeWeb.Page(URI.create("https://ramen.example/"), "text/html", body), null);
        assertThat(MenuPrices.extract(text)).singleElement().extracting(MenuPrices.PriceLine::name).isEqualTo("ラーメン");
    }

    /** Zwei Spalten nebeneinander, gesperrte Überschriften und Zahlen ohne Währung – so sah eine echte Karte aus. */
    @Test
    void pdfMitZweiSpaltenUndOhneWaehrung() throws Exception {
        byte[] file = pdf(new Object[][]{{60, 700, "E N T R A N T E S"}, {320, 700, "P O S T R E S"},
                {60, 680, "Croquetas"}, {240, 680, "8.00"}, {320, 680, "Flan"}, {500, 680, "4.00"},
                {60, 660, "Tortilla"}, {240, 660, "6.50"}, {320, 660, "Tarta de queso"}, {500, 660, "5.50"},
                {60, 640, "Pan con tomate"}, {240, 640, "3.00"}, {320, 640, "Arroz con leche"}, {500, 640, "4.50"},
                {60, 620, "Gazpacho"}, {240, 620, "5.00"}, {320, 620, "Helado"}, {500, 620, "3.50"}, {60, 600, "Abierto 12.00 - 15.00"}});

        assertThat(MenuPrices.extract(PdfMenu.text(file, "€"))).extracting(l -> l.section() + ": " + l.name() + " " + l.amount()).containsExactly(
                "Vorspeise: Croquetas 8.00", "Vorspeise: Tortilla 6.50", "Vorspeise: Pan con tomate 3.00", "Vorspeise: Gazpacho 5.00",
                "Dessert: Flan 4.00", "Dessert: Tarta de queso 5.50", "Dessert: Arroz con leche 4.50", "Dessert: Helado 3.50");
        assertThat(MenuPrices.extract(PdfMenu.text(file, null))).as("ohne bekannte Währung kein Preis").isEmpty();
    }

    /** Die kleine Übersetzung links und der Name der Nachbarspalte stehen fast nebeneinander, aber in anderer Schrift. */
    @Test
    void schriftwechselTrenntSpaltenImPdf() throws Exception {
        byte[] file = pdf(new Object[][]{{60, 700, "Atum 9 EUR"}, {60, 688, "Tuna Bun with Mayonnaise", 9}, {180, 688, "Arroz de Polvo 12 EUR"},
                {60, 660, "Queijo 8 EUR"}, {180, 660, "Camarão 14 EUR"}, {60, 640, "Porco 7 EUR"}, {180, 640, "Bacalhau 15 EUR"}});

        assertThat(MenuPrices.extract(PdfMenu.text(file, null))).extracting(MenuPrices.PriceLine::name)
                .containsExactly("Atum", "Queijo", "Porco", "Arroz de Polvo", "Camarão", "Bacalhau");
    }

    @Test
    void zahlenOhneWaehrungBekommenDieDesLandes() throws Exception {
        String menu = java.util.stream.IntStream.range(0, 8).mapToObj(i -> "<p>Plato " + (char) ('A' + i) + "lfa " + (5 + i) + ",50</p>").collect(java.util.stream.Collectors.joining());
        assertThat(read(new FakeWeb().html("https://casa.es/", menu), "https://casa.es/").lines()).hasSize(8)
                .allSatisfy(l -> assertThat(l.currency()).isEqualTo("EUR"));
        assertThat(read(new FakeWeb().html("https://casa.example/", menu), "https://casa.example/").status()).as("Land unbekannt").isEqualTo("NO_MENU");
        assertThat(read(new FakeWeb().html("https://casa.es/", "<p>Lunes 12.00 - 15.50</p>".repeat(9)), "https://casa.es/").status()).as("Öffnungszeiten").isEqualTo("NO_MENU");
    }

    @Test
    void namenAusDefinitionslistenUndZweisprachigeKarten() {
        assertThat(MenuPrices.extract(MenuReader.htmlText("<dl><dt>Tomato Salad</dt><dd><small>Fresh &amp; Homemade</small><strong>€ 7,50</strong></dd>"
                + "<dt>Tuna Salad</dt><dd><small>Fresh &amp; Homemade</small><strong>€ 8,00</strong></dd></dl>"))).extracting(MenuPrices.PriceLine::name)
                .containsExactly("Tomato Salad – Fresh & Homemade", "Tuna Salad – Fresh & Homemade");
        assertThat(MenuPrices.extract(MenuReader.htmlText("<ul><li><span>12 €</span>Os à moelle<em lang='en'>Bone marrow</em></li></ul>")))
                .extracting(MenuPrices.PriceLine::name).containsExactly("Os à moelle – Bone marrow");
    }

    /** Name als Überschrift, Preis, Beschreibung: Die Beschreibung gehört nicht zum nächsten Gericht. */
    @Test
    void ueberschriftDirektUeberDemPreisIstDerName() {
        assertThat(MenuPrices.extract(MenuReader.htmlText("<h3>Nachos</h3><h4>12 €</h4><p>Con queso fundido</p><h3>\n   Fajitas\n</h3><h4>15 €</h4><p>Con pollo</p>"
                + "<h3></h3><p>Cheese curry</p><h3>チーズカレー</h3><p>900円</p>"))).extracting(MenuPrices.PriceLine::name)
                .containsExactly("Nachos", "Fajitas", "Cheese curry – チーズカレー");
    }

    /** „Nachos Veganos“ klingt wie eine Rubrik, steht aber zwischen anderen Gerichten. */
    @Test
    void gerichtMitDemNamenEinerRubrik() {
        assertThat(MenuPrices.extract(MenuReader.htmlText("<h2>Nachos artesanales</h2><h3>Nachos Llorona</h3><p>Con queso fundido</p><p>12 €</p>"
                + "<h3>Nachos Veganos</h3><p>Con chili de soja</p><p>13 €</p><h2>Postres</h2><p>Flan</p><p>5 €</p>")))
                .extracting(l -> l.section() + ": " + l.name()).containsExactly(
                        "Hauptgericht: Nachos Llorona – Con queso fundido", "Hauptgericht: Nachos Veganos – Con chili de soja", "Dessert: Flan");
    }

    /** Unter „Del huerto“ steht nur ein Gericht, trotzdem heißt es nicht so. Unter „Daiquiri helado“ ist alles Beschreibung. */
    @Test
    void unbekannteRubrikMitEinemGericht() {
        assertThat(MenuPrices.extract(MenuReader.htmlText("<h2>Entrantes</h2><p>Croquetas</p><p>de jamón</p><p>8 €</p>"
                + "<h2>Del huerto</h2><p>Tomate aliñado</p><p>con ventresca</p><p>9 €</p>"
                + "<h2>Cócteles</h2><h3>Daiquiri helado</h3><p>Con ron</p><p>Elige sabor</p><p>Mango, fresa</p><p>7 €</p>")))
                .extracting(MenuPrices.PriceLine::name).containsExactly(
                        "Croquetas – de jamón", "Tomate aliñado – con ventresca", "Daiquiri helado – Con ron Elige sabor Mango, fresa");
    }

    @Test
    void zutatenAlsListe() {
        assertThat(MenuPrices.extract(MenuReader.htmlText("<div><h3>Arepa</h3><ul><li>queso</li><li>pollo</li><li>aguacate</li></ul><span>9 €</span></div>")))
                .extracting(MenuPrices.PriceLine::name).containsExactly("Arepa – queso, pollo, aguacate");
    }

    @Test
    void karteAlsAbschnittDerStartseite() throws Exception {
        String page = "<a href='#carte'>La carte</a><a href='#top'>Top</a><section id='carte'><img src='carte.jpg'></section>";
        MenuReader.Result result = read(new FakeWeb().html("https://casa.example/", page), "https://casa.example/");
        assertThat(result.status()).isEqualTo("NO_PRICES");
        assertThat(result.menuUrl()).isEqualTo("https://casa.example/#carte");
    }

    static byte[] pdf(String... lines) throws IOException {
        Object[][] texts = new Object[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            texts[i] = new Object[]{60, 700 - 16 * i, lines[i]};
        }
        return pdf(texts);
    }

    /** Je Text: x, y, Inhalt und Schriftgröße (sonst 12). */
    static byte[] pdf(Object[][] texts) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (Object[] text : texts) {
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), text.length > 3 ? (int) text[3] : 12);
                    content.beginText();
                    content.newLineAtOffset((int) text[0], (int) text[1]);
                    content.showText((String) text[2]);
                    content.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
