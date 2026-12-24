package com.dmnkels.vacationplanner.integrations.menus;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Speisekarten Stufe 1 (#116): Preise per Regel, Preiskategorie, sichere Abrufe, Kartensuche. */
class MenuPricesTest {

    @Test
    void erkenntPreiseInVielenSchreibweisen() {
        assertThat(MenuPrices.find("Pasta Carbonara 14,50 €")).extracting(MenuPrices.PriceLine::amount, MenuPrices.PriceLine::currency)
                .containsExactly(new BigDecimal("14.50"), "EUR");
        assertThat(MenuPrices.find("Schnitzel € 18.9").amount()).isEqualByComparingTo("18.90");
        assertThat(MenuPrices.find("Salat 9,- €").amount()).isEqualByComparingTo("9");
        assertThat(MenuPrices.find("焼き鳥盛り合わせ ¥1,280").amount()).isEqualByComparingTo("1280");
        assertThat(MenuPrices.find("ラーメン 980円（税込）").currency()).isEqualTo("JPY");
        assertThat(MenuPrices.find("Rösti CHF 18.50").currency()).isEqualTo("CHF");
        assertThat(MenuPrices.find("Burger $12").amount()).isEqualByComparingTo("12");
        assertThat(MenuPrices.find("Menü 1.250 €").amount()).as("Tausenderpunkt").isEqualByComparingTo("1250");
    }

    @Test
    void ohneWaehrungKeinPreis() {
        assertThat(MenuPrices.find("Geöffnet 12-22 Uhr")).isNull();
        assertThat(MenuPrices.find("Tel. 030 123456")).isNull();
        assertThat(MenuPrices.find("Glas Wein 0,2 l")).isNull();
        assertThat(MenuPrices.find("Smørrebrød 89 kr")).as("kr ist mehrdeutig").isNull();
    }

    @Test
    void zeilenOhneDopplungUndHauptwaehrung() {
        List<MenuPrices.PriceLine> lines = MenuPrices.extract("""
                Vorspeisen
                Bruschetta 6,50 €
                Bruschetta 6,50 €
                Pizza Margherita 9,90 €
                Coca-Cola $3
                """);
        assertThat(lines).hasSize(3);
        assertThat(MenuPrices.mainCurrency(lines)).isEqualTo("EUR");
    }

    @Test
    void preiskategorieAusDemOberenViertel() {
        List<BigDecimal> prices = List.of(3, 3.5, 4, 6, 9, 14, 16, 18).stream().map(n -> new BigDecimal(n.toString())).toList();
        assertThat(PriceLevel.typical(prices)).isEqualByComparingTo("14");
        assertThat(PriceLevel.typical(prices.subList(0, 4))).as("zu wenige Preise").isNull();
        assertThat(PriceLevel.of(new BigDecimal("11.90"))).isEqualTo(1);
        assertThat(PriceLevel.of(new BigDecimal("14"))).isEqualTo(2);
        assertThat(PriceLevel.of(new BigDecimal("30"))).isEqualTo(3);
        assertThat(PriceLevel.of(new BigDecimal("80"))).isEqualTo(4);
    }

    @Test
    void sperrtAdressenImEigenenNetz() throws Exception {
        assertThat(SafeWeb.isPublic(InetAddress.getByName("192.168.1.35"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("10.0.0.1"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("127.0.0.1"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("169.254.169.254"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("100.64.1.1"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("::1"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("fd00::1"))).isFalse();
        assertThat(SafeWeb.isPublic(InetAddress.getByName("93.184.216.34"))).isTrue();
        assertThatThrownBy(() -> SafeWeb.check(URI.create("http://127.0.0.1/menu"))).isInstanceOf(SafeWeb.BlockedException.class);
        assertThatThrownBy(() -> SafeWeb.check(URI.create("file:///etc/passwd"))).isInstanceOf(SafeWeb.BlockedException.class);
        assertThatThrownBy(() -> SafeWeb.check(URI.create("https://93.184.216.34:8443/"))).isInstanceOf(SafeWeb.BlockedException.class);
    }

    @Test
    void robotsTxtWirdBeachtet() {
        SafeWeb.Robots robots = SafeWeb.parse("""
                User-agent: Googlebot
                Disallow: /

                User-agent: *
                Disallow: /intern/
                Allow: /intern/karte
                """);
        assertThat(robots.allows("/speisekarte")).isTrue();
        assertThat(robots.allows("/intern/geheim")).isFalse();
        assertThat(robots.allows("/intern/karte.pdf")).isTrue();
        assertThat(SafeWeb.parse("User-agent: *\nDisallow: /").allows("/")).isFalse();
        assertThat(SafeWeb.parse("User-agent: *\nDisallow:").allows("/")).isTrue();
    }

    @Test
    void findetDieKarteUndLiestTabellenzeilen() {
        org.jsoup.nodes.Document doc = org.jsoup.Jsoup.parse("""
                <a href="/kontakt">Kontakt</a>
                <a href="/unsere-speisekarte">Speisekarte</a>
                <a href="https://cdn.example.com/files/Menu_2026.pdf">Menü als PDF</a>
                <a href="mailto:info@example.com">Menü per Mail</a>
                """, "https://trattoria.example/");
        assertThat(MenuReader.candidates(doc)).extracting(URI::toString)
                .containsExactly("https://cdn.example.com/files/Menu_2026.pdf", "https://trattoria.example/unsere-speisekarte");

        String text = MenuReader.htmlText("<table><tr><td>Lasagne</td><td>12,50 €</td></tr><tr><td>Tiramisu</td><td>6 €</td></tr></table>"
                + "<script>var x='99 €';</script>");
        assertThat(MenuPrices.extract(text)).extracting(MenuPrices.PriceLine::line)
                .containsExactly("Lasagne 12,50 €", "Tiramisu 6 €");
    }

    @Test
    void alleBetraegeEinerZeile() {
        assertThat(MenuPrices.all("Tarif 312,40 EUR, Steuern 86,20 EUR, Gesamtpreis 398,60 EUR")).extracting(p -> p.amount().toPlainString())
                .containsExactly("312.40", "86.20", "398.60");
        assertThat(MenuPrices.all("312,40 EUR 86,20 EUR")).hasSize(2);
        assertThat(MenuPrices.all("€ 9,90 / € 12")).extracting(p -> p.amount().toPlainString()).containsExactly("9.90", "12");
        assertThat(MenuPrices.find("Pasta 14,50 € 2 Personen").amount()).isEqualByComparingTo("14.50");
        assertThat(MenuPrices.find("Combo 2 $15").amount()).isEqualByComparingTo("15");
    }

    @Test
    void nameUndPreisInEigenenKaesten() {
        String text = MenuReader.htmlText("""
                <h2>Batidos</h2><p>Coloridas jarritas de 500ml</p>
                <div class="p"><div><h3>Noche en Oaxaca</h3></div><div><p>bebida de coco y fresas</p></div><p>6,95€</p></div>
                <div class="p"><p>4,50€</p><h3>Flan</h3></div>
                <ul><li><div><span>Papas arrugadas</span><span></span><span>6,50€</span></div></li>
                    <li><div><span>Croquetas variadas</span><span>9,50€</span></div><p>Espinacas, Jamón serrano</p></li>
                    <li><div><span>Queso asado</span><span>8,00€</span></div></li></ul>
                """);
        assertThat(MenuPrices.extract(text)).extracting(MenuPrices.PriceLine::line).containsExactly(
                "Noche en Oaxaca bebida de coco y fresas 6,95€", "4,50€ Flan", "Papas arrugadas 6,50€", "Croquetas variadas 9,50€", "Queso asado 8,00€");
    }

    @Test
    void preisAlleinInDerZeileBekommtDenNamenDavorUndZweiteGroessenKeinen() {
        String text = MenuReader.htmlText("""
                <div><p>りんご香るロイヤルミルクティー</p><ul><li>価格</li><li><i>S</i><b>¥560</b></li><li><i>M</i><b>¥610</b></li></ul></div>
                <div><p>ホットコーヒー</p><ul><li><i>S</i><b>¥300</b></li></ul></div>
                """);
        assertThat(MenuPrices.extract(text)).extracting(MenuPrices.PriceLine::line)
                .containsExactly("りんご香るロイヤルミルクティー S ¥560", "M ¥610", "ホットコーヒー S ¥300");
        assertThat(MenuPrices.extract("Vorspeisen\nBruschetta\n6,50 €\n7,00 €")).extracting(MenuPrices.PriceLine::line)
                .containsExactly("Vorspeisen Bruschetta 6,50 €", "7,00 €");
        assertThat(MenuPrices.named("2,50€ / UD.")).isFalse();
        assertThat(MenuPrices.named("ab 5 € pro Person")).isFalse();
        assertThat(MenuPrices.named("Eis 5 €")).isTrue();
    }
}
