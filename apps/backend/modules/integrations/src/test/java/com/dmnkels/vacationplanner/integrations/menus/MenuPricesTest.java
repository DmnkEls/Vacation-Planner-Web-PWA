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
        assertThat(MenuPrices.find("やわらかチキンレッグと野菜 1,480 yen")).satisfies(p -> {
            assertThat(p.amount()).isEqualByComparingTo("1480");
            assertThat(p.currency()).isEqualTo("JPY");
            assertThat(p.name()).isEqualTo("やわらかチキンレッグと野菜");
        });
        assertThat(MenuPrices.find("Tagliere misto Euro 12,00").currency()).isEqualTo("EUR");
        assertThat(MenuPrices.find("Pad Thai 120 Baht").currency()).isEqualTo("THB");
        assertThat(MenuPrices.find("2024 euromillones")).isNull();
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
        assertThat(MenuReader.links(doc, false)).extracting(l -> l.uri().toString())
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
                "Noche en Oaxaca – bebida de coco y fresas 6,95€", "4,50€ Flan", "Papas arrugadas 6,50€", "Croquetas variadas 9,50€", "Queso asado 8,00€");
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
                .containsExactly("Bruschetta 6,50 €", "7,00 €");
        assertThat(MenuPrices.named("2,50€ / UD.")).isFalse();
        assertThat(MenuPrices.named("ab 5 € pro Person")).isFalse();
        assertThat(MenuPrices.named("Eis 5 €")).isTrue();
    }

    /** Name, Preis, Zutaten: Die Zutaten stehen dann direkt über dem nächsten Namen. */
    @Test
    void zutatenlisteUeberDemNamenGehoertZumGerichtDavor() {
        assertThat(MenuPrices.extract("""
                かみふらのポークの
                豚しゃぶとキノコの森
                1,590 yen
                豚しゃぶ・えのき・椎茸・舞茸・人参
                とろとろ炙り角煮
                1,640 yen
                チーズ・納豆・キムチ・温泉卵
                ALL 120 yen
                Premium Steak From
                7,000 yen
                """)).extracting(MenuPrices.PriceLine::name).containsExactly("かみふらのポークの – 豚しゃぶとキノコの森", "とろとろ炙り角煮", "チーズ・納豆・キムチ・温泉卵", "Premium Steak");
    }

    @Test
    void rubrikAusDenUeberschriften() {
        String text = MenuReader.htmlText("""
                <h1>Nuestra carta</h1>
                <h2>Entrantes</h2><p>Croquetas 8 €</p><h3>Pan con tomate</h3><p>4 €</p>
                <h2>Postres caseros</h2><p>Flan 4 €</p>
                <h2>Menú de grupos</h2><p>Menú Lola 25 €</p>
                <p>Bebidas</p><p>Agua 2 €</p>
                """);
        assertThat(MenuPrices.extract(text)).extracting(l -> l.section() + ": " + l.name())
                .containsExactly("Vorspeise: Croquetas", "Vorspeise: Pan con tomate", "Dessert: Flan", "null: Menú Lola", "Getraenk: Agua");
    }

    @Test
    void menueUndKnoepfeDerWebseiteZaehlenNicht() {
        assertThat(MenuPrices.extract("Entrantes\nCarnes\nPostres\nTortilla\n6 €\nPedir\nPollo\n9 €\nPedir\nFlan\n4 €\nPedir"))
                .extracting(l -> l.section() + ": " + l.line()).containsExactly("null: Tortilla 6 €", "null: Pollo 9 €", "null: Flan 4 €");
        assertThat(MenuPrices.extract("Entrantes\nCarnes\nPostres\nEntrantes\nTortilla 6 €")).extracting(MenuPrices.PriceLine::section)
                .as("die wiederholte Überschrift gehört zur Karte").containsExactly("Vorspeise");
    }

    @Test
    void plakateUndAufpreise() {
        assertThat(MenuPrices.extract(MenuPrices.PDF + "Pasta\n9,50 €\nSalat 7,00 €\nPizza 8,00 €\nSuppe 5,00 €\nEis 3,00 €\nTee 2,00 €")).extracting(MenuPrices.PriceLine::line)
                .as("im PDF zählt nur dieselbe Zeile").startsWith("9,50 €", "Salat 7,00 €");
        String poster = MenuPrices.PDF + "9,50 € Pasta\nSalat 7,00 €\n8,00 € Pizza\nSuppe 5,00 €";
        assertThat(MenuPrices.extract(poster)).as("Preis mal vor, mal hinter dem Namen").isEmpty();
        assertThat(MenuPrices.find("13 € Avocado-Toast, mit Lachs +5 €").amount()).isEqualByComparingTo("13");
        assertThat(MenuPrices.find("Extra Käse +1,50 €")).isNull();
        assertThat(MenuPrices.find("13 € Avocado toast, saumon +5 € – Add salmon: €5").amount()).as("Aufpreis in zweiter Schreibweise").isEqualByComparingTo("13");
        assertThat(MenuPrices.extract("13 € Avocado toast, supplément saumon +5 € – Add salmon: €5\nQuiche, supplément salade 3,50 € 9 €\nTee 3 €"))
                .extracting(l -> l.name() + " " + l.amount()).containsExactly("Avocado toast 13", "Quiche 9", "Tee 3");
        assertThat(MenuPrices.extract("Steak surf & turf Extra: gamba's 9,60 €\nExtra mayonaise 0,90 €\nBrood 3,00 €")).extracting(MenuPrices.PriceLine::name).containsExactly("Brood");
    }

    @Test
    void namenOhnePreisSteuerUndHinweise() {
        assertThat(MenuPrices.find("カレー 191円（税込 210円）").amount()).as("bezahlt wird mit Steuer").isEqualByComparingTo("210");
        assertThat(MenuPrices.name("カレー 191円（税込 210円）")).isEqualTo("カレー");
        assertThat(MenuPrices.name("Papas arrugadas ........ 6,50 €")).isEqualTo("Papas arrugadas");
        assertThat(MenuPrices.name("Pasta 14,50 € für zwei Personen")).isEqualTo("Pasta");
        assertThat(MenuPrices.name("4,50 € Flan")).isEqualTo("Flan");
        assertThat(MenuPrices.name("Coca Cola XL 7.50 3.90 €")).as("Preis der anderen Größe").isEqualTo("Coca Cola");
        assertThat(MenuPrices.name("NOVO Arroz de Polvo 18€")).isEqualTo("Arroz de Polvo");
        assertThat(MenuPrices.name("NEW YORK CHEESECAKE 6 €")).isEqualTo("NEW YORK CHEESECAKE");
        assertThat(MenuPrices.find("Quiche 14,50\u202f€").amount()).as("schmales Leerzeichen").isEqualByComparingTo("14.50");
        assertThat(MenuPrices.extract("※会計から50円引き\nDescuento 5 €\nラーメン 980円 ※数量限定")).extracting(MenuPrices.PriceLine::name).containsExactly("ラーメン");
        assertThat(MenuPrices.extract("店頭でお召し上がりください。\nラーメン\n980円")).extracting(MenuPrices.PriceLine::line).containsExactly("ラーメン 980円");
    }

    /** Schmale Spalten: Der Name fängt eine Zeile über dem Preis an. */
    @Test
    void umbrocheneNamenWerdenZusammengesetzt() {
        assertThat(MenuPrices.extract(MenuPrices.PDF + """
                PARA COMEÇAR
                Presunto ibérico . . . . . 24 €
                Morcela
                de Biscaia na "parrilla" . . . . . 16 €
                Alface com ceboleto
                da horta de Hernani . . . . 4,50 € (½ dose) . 8 €
                "Cogote" de pescada
                (recomendado para 2-3 pessoas) . . . 8 €/ 100g
                Grelhamos tudo sobre carvão.
                do nosso mar 21 €
                Tarta de queijo 7 €
                Café 2 €
                """)).extracting(l -> l.section() + ": " + l.name() + " " + l.amount() + " " + l.unit()).containsExactly(
                "Vorspeise: Presunto ibérico 24 ", "Vorspeise: Morcela de Biscaia na \"parrilla\" 16 ", "Vorspeise: Alface com ceboleto da horta de Hernani 8 ",
                "Vorspeise: \"Cogote\" de pescada (recomendado para 2-3 pessoas) 8 pro 100 g", "Vorspeise: do nosso mar 21 ", "Vorspeise: Tarta de queijo 7 ", "Vorspeise: Café 2 ");
        assertThat(MenuPrices.extract("Manju Set\nwith Hot Tea ¥700\nwith Iced Tea ¥730\nAnmitsu ¥900\nSoba ¥980\nUdon ¥880")).extracting(MenuPrices.PriceLine::name)
                .containsExactly("Manju Set with Hot Tea", "Manju Set with Iced Tea", "Anmitsu", "Soba", "Udon");
        assertThat(MenuPrices.extract("Margherita\ntomate, mozzarella 8 €\nDiavola 9 €\nTiramisu 5 €")).extracting(MenuPrices.PriceLine::name)
                .containsExactly("Margherita – tomate, mozzarella", "Diavola", "Tiramisu");
        assertThat(MenuPrices.extract("Tapas\npapas arrugadas 6 €\nhummus 5 €\nPara todos\ncroquetas 7 €")).extracting(MenuPrices.PriceLine::name)
                .as("alles klein geschrieben").containsExactly("papas arrugadas", "hummus", "croquetas");
    }

    /** „並盛 718円“ (normale Portion): Das Gericht steht darüber. „半玉：−￥100“ ist ein Abzug. */
    @Test
    void portionenSindKeineGerichte() {
        assertThat(MenuPrices.named("並盛 718円")).isFalse();
        assertThat(MenuPrices.named("(ショット) 500円")).isFalse();
        assertThat(MenuPrices.named("ミニ丼 500円")).isTrue();
        assertThat(MenuPrices.extract("牛皿定食\n並盛 718円")).extracting(MenuPrices.PriceLine::name).containsExactly("牛皿定食 並盛");
        assertThat(MenuPrices.extract("半玉：−￥100 / 1.5玉：＋￥100\nもち ￥150")).extracting(MenuPrices.PriceLine::name).containsExactly("もち");
    }

    /** Zwei Spalten nebeneinander: Neben der Überschrift steht der Preis eines Gerichts aus der anderen Spalte. */
    @Test
    void rubrikNebenEinemPreisIstKeinGericht() {
        assertThat(MenuPrices.extract(MenuPrices.PDF + "Pan 2 €\nCroquetas 6 €\nTortilla 5 €\nCARNES 8 €\nSolomillo 19 €")).extracting(l -> l.section() + ": " + l.name())
                .containsExactly("null: Pan", "null: Croquetas", "null: Tortilla", "Hauptgericht: Solomillo");
        assertThat(MenuPrices.extract(MenuPrices.PDF + "PAN 2 €\nPIZZA 6 €\nTORTILLA 5 €")).as("alles groß geschrieben").hasSize(3);
    }

    @Test
    void wofuerDerPreisGilt() {
        assertThat(MenuPrices.find("Chuletón 72 €/kg").unit()).isEqualTo("pro kg");
        assertThat(MenuPrices.find("Lubina 5,50 € / 100 gr.").unit()).isEqualTo("pro 100 g");
        assertThat(MenuPrices.find("Rías Baixas (6,00€ la copa)").unit()).isEqualTo("pro Glas");
        assertThat(MenuPrices.find("Menú 25 € p.p.").unit()).isEqualTo("pro Person");
        assertThat(MenuPrices.find("Ostra 3,50 €/ud").unit()).isEqualTo("pro Stück");
        assertThat(MenuPrices.find("Presunto 100 g 8,50 €").unit()).as("so groß ist die Portion").isEmpty();
        assertThat(MenuPrices.find("Pasta 14,50 € para dos").unit()).isEmpty();
        assertThat(MenuPrices.byWeight("Rinderkotelett (pro kg)")).isTrue();
        assertThat(MenuPrices.byWeight("Paella (pro Person)")).isFalse();
        assertThat(MenuPrices.extract("Añares, Reserva\n(9 €/copa)")).extracting(l -> l.name() + " " + l.unit()).containsExactly("Añares, Reserva pro Glas");
    }

    @Test
    void halbePortionenUndTippfehler() {
        assertThat(MenuPrices.find("Ensaladilla ½ ración 5 € · ración 9 €")).satisfies(l -> {
            assertThat(l.amount()).isEqualByComparingTo("9");
            assertThat(l.name()).isEqualTo("Ensaladilla");
        });
        assertThat(MenuPrices.find("Medialunas 2 € · con jamón 3 €").amount()).isEqualByComparingTo("2");
        assertThat(MenuPrices.extract("Sopa 3,50 €\nArroz 5,80 €\nPato 5,830 €\nGambas 12,00 €")).extracting(MenuPrices.PriceLine::name)
                .as("5,830 € ist auf dieser Karte kein Tausender").containsExactly("Sopa", "Arroz", "Gambas");
        assertThat(MenuPrices.extract("Vin 1.250 €\nSopa 3,50 €\nArroz 5,80 €\nGambas 12,00 €")).hasSize(4);
        assertThat(MenuPrices.extract("Flan 4.50 €\nFlan ..... 4,50 €\nFLAN 4,5 €\nFlan 5 €")).extracting(MenuPrices.PriceLine::line)
                .as("dasselbe Gericht zum selben Preis").containsExactly("Flan 4.50 €", "Flan 5 €");
        assertThat(MenuPrices.extract("Gift card 50 €\nBono regalo 30 €\nVale do Homem 18 €")).extracting(MenuPrices.PriceLine::name).containsExactly("Vale do Homem");
    }

    private static List<String> shown(String card) {
        return MenuPrices.extract(card).stream().map(l -> l.name() + " | " + l.amount().stripTrailingZeros().toPlainString() + " | " + l.unit()).toList();
    }

    /** Neben der halben Portion zählt der Preis der ganzen, egal wie die Karte beide schreibt. */
    @Test
    void ganzePortionStattDerHalben() {
        for (String card : List.of("Nachos media 8 € / ración 12 €", "Nachos Media: 8€. - Entera: 12€", "Nachos 12 € 1/2 8 €", "Nachos . . . 8 € (½ ración) . . 12 €",
                "Nachos 1 ración: 12 € // Media ración: 8 €", "Nachos Tapa (2 uds.) 3 € · Media (4 uds.) 8 € · Ración (8 uds.) 12 €",
                "Nachos\n1/2\n8 €\nRACIÓN\n12 €", "Nachos\nMedia: 8 € - Entera: 12 €")) {
            assertThat(shown(card)).as(card).containsExactly("Nachos | 12 | ");
        }
        assertThat(shown("Nachos\nMedia (4U) 8 €\nRación (8U) 12 €\nTortilla\nTapa 3 €\nRación 9 €")).containsExactly("Nachos Ración (8U) | 12 | ", "Tortilla Ración | 9 | ");
        assertThat(shown("JAMÓN IBÉRICO RACIÓN ENTERA 25 €")).as("gilt ohnehin").containsExactly("JAMÓN IBÉRICO | 25 | ");
    }

    /** Steht nur der Preis der halben da, sagt die App das dazu. */
    @Test
    void halbePortionStehtDabei() {
        assertThat(shown("Papas arrugadas 1/2 ración 4,50 €\nFoie\nMedia 15 €\n½ pollo asado 8 €\nQuesos (media 11 €)")).containsExactly(
                "Papas arrugadas | 4.5 | halbe Portion", "Foie | 15 | halbe Portion", "pollo asado | 8 | halbe Portion", "Quesos | 11 | halbe Portion");
        assertThat(shown("Jamón (también media ración) 18 €\nQueso disponible en media ración 14 €\nKäseplatte (auch als halbe Portion) 16 €\nFromages, demi-portion possible 13 €\n"
                + "Pulpo (también media ración 11 €) 20 €\nLomo 19 € (también media ración 10 €)")).as("nur ein Hinweis, der Preis gilt für die ganze").containsExactly(
                "Jamón | 18 | ", "Queso | 14 | ", "Käseplatte | 16 | ", "Fromages | 13 | ", "Pulpo | 20 | ", "Lomo | 19 | ");
        assertThat(shown("Agua 1/2 l 2 €\nVino 1/2 botella 9 €\n1/2 docena de ostras 12 €\nMedialunas 3 €")).as("Größen").allSatisfy(l -> assertThat(l).endsWith(" | "));
    }

    /** „Glas 7,95 €, Krug 19,95 €“ unter einer Überschrift und den Sorten: zwei Preise für ein Getränk, nicht „Krug“. */
    @Test
    void glasUndKrugGehoerenZurUeberschrift() {
        assertThat(shown(MenuPrices.HEADING + "3Daiquiri helado\nCon ron y fruta natural\n1. Elige el borde de tu copa\nPiña – Mandarina\nCopa\n6,50 €\nJarra\n18 €\n"
                + MenuPrices.HEADING + "3Limonada\n3 €")).containsExactly(
                "Daiquiri helado – Con ron y fruta natural 1. Elige el borde de tu copa Piña – Mandarina | 6.5 | pro Glas",
                "Daiquiri helado – Con ron y fruta natural 1. Elige el borde de tu copa Piña – Mandarina | 18 | pro Krug", "Limonada | 3 | ");
    }

    @Test
    void groesseUeberOderUnterDemPreis() {
        assertThat(shown("Vino tinto\nCopa\n3 €\nBotella\n15 €\nNachos\n1/2\n8 €\nRación\n12 €")).containsExactly(
                "Vino tinto | 3 | pro Glas", "Vino tinto | 15 | pro Flasche", "Nachos | 12 | ");
        assertThat(shown("Vino tinto\n3 €\nCopa\n15 €\nBotella\nNachos\n8 €\n1/2\n12 €\nRación")).containsExactly(
                "Vino tinto | 3 | pro Glas", "Vino tinto | 15 | pro Flasche", "Nachos | 12 | ");
    }

    /** Eine Spalte mit Namen, eine mit Preisen: Nur bei gleich vielen ist klar, was zusammengehört. */
    @Test
    void preiseInEinerEigenenSpalte() {
        assertThat(shown("Sopa\nPaella\nFlan\n6 €\n14 €\n5 €")).containsExactly("Sopa | 6 | ", "Paella | 14 | ", "Flan | 5 | ");
        assertThat(shown("Sopa\nPaella\nFlan\nPan\n6 €\n14 €\n5 €")).allSatisfy(l -> assertThat(l).startsWith(" | "));
    }

    @Test
    void ungewoehnlicheSchreibweisenUndMengen() {
        assertThat(shown("Arroz 12’90 €\nPulpo 18 ,50 €\nMenu du jour 12€50\nMozzarella 21€ 250G\nRollitos 17 € 4 uds.\nBarolo 2016 €45\n唐揚げ 980円 2個")).containsExactly(
                "Arroz | 12.9 | ", "Pulpo | 18.5 | ", "Menu du jour | 12.5 | ", "Mozzarella | 21 | ", "Rollitos | 17 | ", "Barolo 2016 | 45 | ", "唐揚げ | 980 | ");
        assertThat(MenuPrices.named("Pedir 12 €")).as("Knopf zum Bestellen").isFalse();
    }
}
