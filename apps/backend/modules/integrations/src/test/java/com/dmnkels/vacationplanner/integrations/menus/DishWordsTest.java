package com.dmnkels.vacationplanner.integrations.menus;

import org.junit.jupiter.api.Test;

import static com.dmnkels.vacationplanner.integrations.menus.DishWords.Verdict.OPEN;
import static com.dmnkels.vacationplanner.integrations.menus.DishWords.Verdict.RIGHT;
import static com.dmnkels.vacationplanner.integrations.menus.DishWords.Verdict.WRONG;
import static org.assertj.core.api.Assertions.assertThat;

/** Küchenwörterbuch (#111): Zutaten müssen in der Übersetzung stehen, und es darf keine dazukommen. */
class DishWordsTest {

    final DishWords words = new DishWords();

    @Test
    void findetLangeAusdrueckeVorKurzen() {
        assertThat(words.find("PAPAS ARRUGADAS con cosas").known()).containsOnlyKeys("papas arrugadas");
        assertThat(words.find("Papas arrugadas con cosas").unknown()).containsExactly("cosas");
        assertThat(words.find("タラコのクリームグラタン").known()).containsOnlyKeys("タラコ", "クリーム", "グラタン");
        assertThat(words.find("Gambas al ajillo (6 uds)").unknown()).isEmpty();
    }

    @Test
    void erkenntAndereEndungen() {
        assertThat(words.whole("Alici fritte")).isNull();
        assertThat(words.find("Alici fritte (veg)").unknown()).isEmpty();
        assertThat(words.check("Alici fritte", "Frittierte Sardellen")).isEqualTo(RIGHT);
        assertThat(words.whole("Carciofo")).isEqualTo("Artischocken");
        assertThat(words.whole("Pesce")).as("gleicher Stamm wie „pesca“ (Pfirsich)").isEqualTo("Fisch");
        assertThat(words.whole("Pesca")).isEqualTo("Pfirsich");
        assertThat(words.find("Coca Cola").known()).as("„cola“ ist kein „col“ (Kohl)").containsOnlyKeys("coca cola");
        assertThat(words.check("Tagliatelle ai porcini", "Tagliatelle mit Steinpilzen")).isEqualTo(RIGHT);
    }

    /** „なめらかに“ (cremig) enthält „かに“ (Krabbe), „したこだわり“ enthält „たこ“ (Oktopus). */
    @Test
    void kurzeSilbenMittenImWortZaehlenNicht() {
        assertThat(words.find("なめらかにした こだわり").known()).isEmpty();
        assertThat(words.find("かにとうにのパスタ").known()).containsOnlyKeys("かに", "うに", "パスタ");
    }

    /** „スイカ“ (Wassermelone) enthält „イカ“ (Tintenfisch), „シーチキン“ (Thunfisch) enthält „チキン“ (Hähnchen). */
    @Test
    void kurzeKatakanaMittenImWortZaehlenNicht() {
        assertThat(words.whole("スイカ")).isEqualTo("Wassermelone");
        assertThat(words.whole("シーチキン")).isEqualTo("Thunfisch");
        assertThat(words.find("100グラム").known()).as("Gramm ist kein Lamm").isEmpty();
        assertThat(words.find("トマトスライス").known()).as("Scheiben sind kein Reis").containsOnlyKeys("トマト", "スライス");
        assertThat(words.find("チキンカツ").known()).containsOnlyKeys("チキン", "カツ");
        assertThat(words.whole("天丼")).isEqualTo("Tempura auf Reis");
        assertThat(words.german("Moyashi-chireme")).as("nur Umschrift").isFalse();
    }

    @Test
    void uebersetztEinzelneBegriffeSelbst() {
        assertThat(words.whole("Albóndigas")).isEqualTo("Hackbällchen");
        assertThat(words.whole("ハイボール")).as("mit Erklärung").isEqualTo("Highball (Whisky-Soda)");
        assertThat(words.whole("Albóndigas de la abuela")).as("nicht der ganze Name").isNull();
        assertThat(words.whole("Pan sin gluten")).isNull();
        assertThat(words.whole("Agua sin gas")).as("eigener Eintrag").isEqualTo("Wasser ohne Kohlensäure");
        assertThat(words.whole("Conejo en salmorejo")).as("auf den Kanaren keine Tomatensuppe").isEqualTo("Kaninchen in kanarischer Marinade");
        assertThat(words.whole("Cerveza Tropical")).as("Marke").isEqualTo("Tropical (kanarisches Bier)");
        assertThat(DishWords.ownName("El dorado")).as("ausgedachter Name, keine Goldbrasse").isTrue();
        assertThat(DishWords.ownName("La ensalada de la casa")).isFalse();
    }

    /** Kennt das Wörterbuch jedes Wort, braucht es kein Modell; das wichtigste steht im Japanischen am Ende. */
    @Test
    void setztJapanischeNamenSelbstZusammen() {
        assertThat(words.translate("くじら汁")).isEqualTo("Suppe mit Walfleisch");
        assertThat(words.translate("かきとしいたけのリゾット")).isEqualTo("Risotto mit Austern und Pilzen");
        assertThat(words.translate("マグロ刺身")).isEqualTo("Sashimi aus Thunfisch");
        assertThat(words.translate("あじの酢の物")).isEqualTo("Stöcker in Essig angemacht");
        assertThat(words.translate("あじのたたき")).isEqualTo("Stöcker, fein gehackt oder kurz angebraten");
        assertThat(words.translate("かきバター")).as("Butter ist nicht das Gericht").isEqualTo("Austern mit Butter");
        assertThat(words.translate("蒸し鶏の香味ソース")).isEqualTo("Hähnchen mit Kräutersoße, gedämpft");
        assertThat(words.translate("ペンネアラビアータ")).isEqualTo("Penne Arrabbiata");
        assertThat(words.translate("かき揚げ天")).as("Tempura steckt schon darin").isEqualTo("Gemüse-Tempura");
        assertThat(words.translate("海老の唐揚げ")).as("frittierte Garnelen, kein Hähnchen").isEqualTo("Garnelen, frittiert");
        assertThat(words.translate("鮭いくら丼")).as("Lachs und Lachsrogen").isEqualTo("Reisschale mit Lachs und Lachsrogen");
        assertThat(words.translate("卵かけご飯")).isEqualTo("Reis mit rohem Ei");
        assertThat(words.translate("汁なし担々麺")).isEqualTo("Scharfe Sesamnudeln ohne Brühe");
        assertThat(words.translate("本日のケーキ")).isEqualTo("Kuchen des Tages");
        assertThat(words.translate("タコ唐揚げ")).isEqualTo("Oktopus, frittiert");
        assertThat(words.translate("唐揚げ定食")).isEqualTo("Set mit frittiertem Hähnchen");
        assertThat(words.translate("月見うどん")).isEqualTo("Udon mit rohem Ei");
        assertThat(words.translate("温泉卵うどん")).isEqualTo("Udon mit weichem Ei");
        assertThat(words.translate("広島お好み焼き")).as("Ort, keine Zutat").isEqualTo("Okonomiyaki (herzhafter Pfannkuchen), Hiroshima");
        assertThat(words.translate("キムチやきそば（うどん）")).isEqualTo("Gebratene Nudeln mit Kimchi (Udon)");
        assertThat(words.translate("グラスワイン（赤）")).isEqualTo("Wein, Glas (rot)");
        assertThat(words.translate("Croquetas (jamón)")).isEqualTo("Kroketten (Schinken)");
        assertThat(words.translate("かぜぱん焼き")).as("unbekanntes Wort").isNull();
        assertThat(words.translate("わさび抜き寿司")).as("ohne Wasabi").isNull();
        assertThat(words.translate("Pulpo asado")).as("übersetzt das Modell").isNull();
    }

    @Test
    void weinwoerterMachenAusEinemNamenKeinGericht() {
        assertThat(words.translatable("Paisajes de las Islas Reserva")).isFalse();
        assertThat(words.translatable("Blanc de blancs de Raventos")).isFalse();
        assertThat(words.translatable("Vino tinto Reserva")).isTrue();
        assertThat(words.translatable("Mojito de la casa")).isTrue();
    }

    /** Mengen und mehrere Gerichte in einem Namen übersetzt das Modell schöner; scheitert es, bleibt die Liste. */
    @Test
    void nenntZurNotAlleWoerterHintereinander() {
        assertThat(words.translate("天丼 えび1、きす1")).isNull();
        assertThat(words.list("天丼 えび1、きす1")).isEqualTo("Tempura auf Reis, Garnelen, Weißfisch");
        assertThat(words.list("天丼 とくべつ")).as("unbekanntes Wort").isNull();
        assertThat(words.translate("Conejo frito")).as("„Frittiertes Kaninchen“ sagt das Modell schöner").isNull();
        assertThat(words.list("Conejo frito")).isEqualTo("Kaninchen, frittiert");
        assertThat(words.list("Gestoomde tarbot")).as("das Gericht zuerst").isEqualTo("Steinbutt, gedämpft");
        assertThat(words.list("Café con leche vegetal")).isEqualTo("Milchkaffee mit pflanzlicher Milch");
        assertThat(words.list("Pollo sin gluten")).as("„ohne“ geht in einer Liste verloren").isNull();
    }

    @Test
    void prueftUebersetzungen() {
        assertThat(words.check("Ensalada (con pollo)", "Salat (mit Hähnchen)")).as("steht in der Klammer").isEqualTo(RIGHT);
        assertThat(words.check("Secret del Priorat", "Secreto del Priorat")).as("Weinname, kein Schweinefleisch").isEqualTo(WRONG);
        assertThat(words.check("Pulpo a la plancha", "Gegrillter Oktopus")).isEqualTo(RIGHT);
        assertThat(words.check("Pulpo a la plancha", "Gegrilltes Hähnchen")).as("Zutat vertauscht").isEqualTo(WRONG);
        assertThat(words.check("Pulpo a la plancha", "Gegrillter Oktopus mit Kartoffeln")).as("Zutat erfunden").isEqualTo(WRONG);
        assertThat(words.check("Queso herreño", "Herreño-Käse")).as("Eigenname bleibt stehen").isEqualTo(RIGHT);
        assertThat(words.check("Queso herreño", "Schmiedekäse")).as("unbekanntes Wort übersetzt").isEqualTo(OPEN);
        assertThat(words.check("Tarta sin huevo", "Kuchen mit Ei")).isEqualTo(WRONG);
        assertThat(words.check("Tarta sin huevo", "Kuchen ohne Ei")).isEqualTo(RIGHT);
        assertThat(words.check("Papas arrugadas", "Runzelkartoffeln")).as("keine zusätzlichen Kartoffeln").isEqualTo(RIGHT);
        assertThat(words.check("カルボナーラ", "")).isEqualTo(WRONG);
        assertThat(words.check("Pollo a la brasa", "Hähnchen vom Holzkohlegrill")).as("kein Kohl").isEqualTo(RIGHT);
        assertThat(words.check("Trio de quesos", "Dreierlei Käse")).as("keine Eier").isNotEqualTo(WRONG);
        assertThat(words.check("Pan casero", "Portion hausgemachtes Brot")).as("kein Portwein").isEqualTo(RIGHT);
        assertThat(words.check("Pollo al dente", "Hähnchen, al dente")).as("keine Ente").isEqualTo(RIGHT);
        assertThat(words.check("Sidra Ladrón de Manzanas", "Apfelwein Ladrón de Apfel")).as("halb übersetzt").isEqualTo(WRONG);
    }

    @Test
    void nenntDieZutatenEinerBeschreibung() {
        assertThat(words.ingredients("tortilla de trigo a la parrilla rellena de queso, pollo y cebolla, sin ajo"))
                .containsExactly("Weizentortilla", "Käse", "Hähnchen", "Zwiebel");
        assertThat(words.ingredients("pan-fried oyster mushrooms")).as("weder Brot noch Austern").containsExactly("Pilze");
        assertThat(words.ingredients("maíz con tajín y polvo de kikos")).as("weder Eintopf noch Oktopus").containsExactly("Mais", "Tajín");
        assertThat(words.ingredients("si te gusta el picante")).as("„te“ ist hier kein Tee").isEmpty();
    }

    @Test
    void erkenntDieRubrikAmWichtigstenWort() {
        assertThat(words.section("Ensalada de pollo")).isEqualTo("Vorspeise");
        assertThat(words.section("チキンのサラダ")).isEqualTo("Vorspeise");
        assertThat(words.section("ナポリタン 300g")).isEqualTo("Hauptgericht");
        assertThat(words.section("Tarta de queso con arándanos")).isEqualTo("Dessert");
        assertThat(words.section("Pollo asado")).isNull();
    }

    /** „Hähnchen mit Pilzen“ braucht kein Sprachmodell; was sich nicht sicher beugen lässt, schon. */
    @Test
    void uebersetztAufzaehlungenPerRegel() {
        assertThat(words.translate("Galinha com cogumelos e algas")).isEqualTo("Hähnchen mit Pilzen und Algen");
        assertThat(words.translate("Tortilla de trigo con queso, cebolla y maíz")).isEqualTo("Weizentortilla mit Käse, Zwiebel und Mais");
        assertThat(words.translate("Rice with prawns")).isEqualTo("Reis mit Garnelen");
        assertThat(words.translate("Omelette aux champignons")).isEqualTo("Omelett mit Pilzen");
        assertThat(words.translate("Gelato al limone")).as("Zitroneneis").isNull();
        assertThat(words.translate("Pollo al ajillo")).as("Zubereitung, keine Zutat").isEqualTo("Hähnchen in Knoblauchöl");
        assertThat(words.translate("Gambas a la plancha")).isEqualTo("Garnelen vom Grill");
        assertThat(words.translate("Costelas com jiao yan")).isEqualTo("Rippchen mit Salz und Pfeffer gebacken");
        assertThat(words.translate("Tonnarelli co’i carciofi")).isEqualTo("Tonnarelli mit Artischocken");
        assertThat(words.translate("Arroz com pato assado")).as("„mit gebratene Ente“ wäre falsch gebeugt").isNull();
        assertThat(words.translate("Pasta con salsa sin gluten")).isNull();
    }

    /** Soßen und Zutaten mit Eigenschaftswort stehen im dritten Fall. */
    @Test
    void beugtSossenUndEigenschaften() {
        assertThat(words.translate("Garnalen in kerrie saus")).isEqualTo("Garnelen in Currysoße");
        assertThat(words.translate("Kip in zoetzure saus")).isEqualTo("Hähnchen in süßsaurer Soße");
        assertThat(words.translate("Garnalen in zwartebonen saus")).isEqualTo("Garnelen in Soße aus schwarzen Bohnen");
        assertThat(words.translate("Albóndigas en salsa de tomate")).isEqualTo("Hackbällchen in Tomatensoße");
        assertThat(words.translate("Rice with black beans")).isEqualTo("Reis mit schwarzen Bohnen");
        assertThat(words.translate("Chicken with white rice")).isEqualTo("Hähnchen mit weißem Reis");
        assertThat(words.translate("Steak con patatas fritas")).isEqualTo("Steak mit Pommes frites");
    }

    /** „Pizza tonno“, „Fish tacos“: Grundgericht und Belag, in beiden Reihenfolgen. */
    @Test
    void grundgerichtUndWasDarinIst() {
        assertThat(words.translate("Pizza tonno e cipolla")).isEqualTo("Pizza mit Thunfisch und Zwiebel");
        assertThat(words.translate("Enchiladas de Verduras")).isEqualTo("Enchiladas (gefüllte Tortillas, überbacken) mit Gemüse");
        assertThat(words.translate("Camarão chop suey")).isEqualTo("Chop Suey (gebratenes Gemüse mit Soße) mit Garnelen");
        assertThat(words.translate("Frittata de cebolla (veg)")).isEqualTo("Omelett mit Zwiebel (vegetarisch)");
        assertThat(words.translate("Revuelto de champiñones y gambas")).isEqualTo("Rührei mit Pilzen und Garnelen");
        assertThat(words.translate("Carne de porco acre-doce")).isEqualTo("Schweinefleisch süßsauer");
        assertThat(words.translate("Pollo y arroz")).as("kein Reisgericht").isNull();
        assertThat(words.translate("Noodle salad")).as("keine Nudeln mit Salat").isNull();
        assertThat(words.translate("Pizza sin queso")).isNull();
    }

    /** Aus „(veg)“ hatte das Modell „(vegan)“ gemacht – bei einem Omelett. */
    @Test
    void ernaehrungsangabenNurWennSieAufDerKarteStehen() {
        assertThat(words.check("Cicoria ripassata (veg)", "Gebratener Chicorée (vegan)")).isEqualTo(WRONG);
        assertThat(words.check("Cicoria ripassata (veg)", "Gebratener Chicorée (vegetarisch)")).isNotEqualTo(WRONG);
        assertThat(words.check("Bizcocho casero", "Hausgemachter Kuchen, glutenfrei")).isEqualTo(WRONG);
        assertThat(words.check("Hamburguesa vegana", "Veganer Burger")).isEqualTo(RIGHT);
        assertThat(words.check("Hamburguesa vegetal", "Veganer Burger")).as("vegetarisch, nicht vegan").isEqualTo(WRONG);
        assertThat(words.check("Pizza sin gluten", "Glutenfreie Pizza")).isEqualTo(RIGHT);
        assertThat(words.translate("Pizza sin gluten")).as("nie ohne den Hinweis").isNull();
        assertThat(words.list("Pizza de queso sin lactosa")).isNull();
        assertThat(words.corrected("Veganische Kroketten in süßsauerer Soße")).isEqualTo("Vegane Kroketten in süßsaurer Soße");
        assertThat(words.corrected("Vegetarische Paella, süßsauer")).isEqualTo("Vegetarische Paella, süßsauer");
    }

    /** Fälle aus echten Karten, bei denen eine Zutat dastand, die nicht im Gericht ist. */
    @Test
    void nenntKeineZutatDieNichtDrinIst() {
        assertThat(words.translate("Parmigiana de carciofi (veg)")).as("ohne Aubergine").isEqualTo("Artischockenauflauf mit Tomate und Käse (vegetarisch)");
        assertThat(words.translate("Parmigiana di melanzane")).isEqualTo("Auberginenauflauf mit Tomate und Käse");
        assertThat(words.list("Pataniscas de choco")).as("ohne Stockfisch").isEqualTo("Pataniscas (frittierte Küchlein), Tintenfisch");
        assertThat(words.translate("Pataniscas de bacalhau")).isEqualTo("Stockfischküchlein");
        assertThat(words.ingredients("Gambas flambées au pastis")).as("Anisschnaps, keine Pasta").containsExactly("Garnelen");
        assertThat(words.translate("Bao de Caranguejo")).isEqualTo("Bao (gedämpftes Brötchen) mit Krebs");
        assertThat(words.check("Bao especial de Caranguejo", "Spezial Bao-Kruste mit Krebs")).as("Kruste erfunden").isEqualTo(WRONG);
        assertThat(words.check("Polvo braseado", "Gegrillter Oktopus")).as("„braseado“ heißt gegrillt oder geschmort").isEqualTo(OPEN);
        assertThat(words.translate("Atum Braseado com Burrata e Pesto")).isEqualTo("Kurz angebratener Thunfisch mit Burrata und Pesto");
        assertThat(words.translate("Tong zout en peper")).as("Seezunge, keine Zunge").isEqualTo("Seezunge mit Salz und Pfeffer");
        assertThat(words.ingredients("Veggie burger Beyond Meat, sauce maison")).as("der Burger fehlt nicht").contains("Vegetarischer Burger");
        assertThat(words.ingredients("nuestro famoso postre con leche")).as("„Dessert“ ist keine Zutat").containsExactly("Milch");
    }

    /** Das Modell nimmt die Grundform aus der Wörterliste und beugt sie nicht immer. */
    @Test
    void berichtigtEndungenAmAnfang() {
        assertThat(words.corrected("Frittierte Oktopus mit Tatar-Sauce")).isEqualTo("Frittierter Oktopus mit Tatar-Sauce");
        assertThat(words.corrected("Kalt Udon mit Ei")).isEqualTo("Kalte Udon mit Ei");
        assertThat(words.corrected("Veganer Champignon-Curry (Indien)")).isEqualTo("Veganes Champignon-Curry (Indien)");
        assertThat(words.corrected("weiß Reis")).isEqualTo("Weißer Reis");
        assertThat(words.corrected("Veganer Fajita")).isEqualTo("Vegane Fajita");
        assertThat(words.corrected("Spezial belegtes Brötchen")).isEqualTo("Belegtes Brötchen spezial");
        assertThat(words.corrected("Kleines belegtes Brötchen")).isEqualTo("Kleines belegtes Brötchen");
        assertThat(words.corrected("Hausgemachte Pommes frites")).isEqualTo("Hausgemachte Pommes frites");
        assertThat(words.corrected("Schweinesteak & vom Grill Hähnchenbrust")).isEqualTo("Schweinesteak & Hähnchenbrust vom Grill");
        assertThat(words.corrected("Jakobsmuscheln vom Grill mit Saquê")).isEqualTo("Jakobsmuscheln vom Grill mit Saquê");
        assertThat(words.corrected("Rotter Curry von Ente")).isEqualTo("Rotes Curry von Ente");
        assertThat(words.corrected("geschmorner Oktopus kanarischer Art")).isEqualTo("Geschmorter Oktopus kanarischer Art");
        assertThat(words.corrected("Frittiene Kroketten, geschmorene Bananen")).isEqualTo("Frittierte Kroketten, geschmorte Bananen");
        assertThat(words.corrected("Rührei von süßer Blutwurst")).isEqualTo("Rührei mit süßer Blutwurst");
        assertThat(words.corrected("Salat von Virginia")).as("keine Zutat").isEqualTo("Salat von Virginia");
        assertThat(words.corrected("Blutwurst Christian Parra , Püree")).isEqualTo("Blutwurst Christian Parra, Püree");
        assertThat(words.corrected("")).isEmpty();
        assertThat(words.explain("Hot Sencha Green Tea", "Warmer Sencha, grüner Tee")).isEqualTo("Warmer Sencha, grüner Tee");
    }

    /** Dasselbe Wort, je nach Zusatz etwas anderes. */
    @Test
    void woerterMitMehrerenBedeutungen() {
        assertThat(words.whole("Pastel de coco")).isEqualTo("Kokoskuchen");
        assertThat(words.whole("Pastel de carne")).isEqualTo("Fleischpastete");
        assertThat(words.translate("Pollo con salsa satay")).as("Soße, kein Spieß").isEqualTo("Hähnchen mit Erdnusssoße");
        assertThat(words.list("Pollo al mole satay")).isEqualTo("Hähnchen, Erdnusssoße");
        assertThat(words.whole("Frozen Margarita")).isEqualTo("Frozen Margarita (eisgekühlter Tequila-Cocktail)");
        assertThat(words.whole("Pizza Margherita")).isEqualTo("Pizza Margherita");
        assertThat(words.whole("Clara con limón")).isEqualTo("Bier mit Limonade");
        assertThat(words.whole("Clara de huevo")).isEqualTo("Eiweiß");
        assertThat(words.whole("Caña de lomo")).as("kein Bier vom Fass").isEqualTo("Luftgetrockneter Schweinerücken (Lomo)");
        assertThat(words.translate("Tarta de queso con caramelo salado")).as("kein Salat").isEqualTo("Käsekuchen mit gesalzenem Karamell");
        assertThat(words.list("Medio pollo asado")).isEqualTo("Halbes Hähnchen, gebraten");
        assertThat(words.translate("鶏むね肉のタンタンメン")).as("keine Zunge").isEqualTo("Scharfe Sesamnudeln mit Hähnchenbrust");
    }

    /** „Calabria“ allein ist eine Pizza, erst „di Calabria“ nennt die Herkunft. „Tinto“ ist Rotwein, keine Tinte. */
    @Test
    void herkunftAufEuropaeischenKarten() {
        assertThat(words.translate("Torreznos de Soria")).isEqualTo("Knuspriger Schweinebauch aus Soria");
        assertThat(words.translate("Limoni di Sicilia")).isEqualTo("Zitrone aus Sizilien");
        assertThat(words.translate("Calabria")).isNull();
        assertThat(words.translate("Agua de Valencia")).isEqualTo("Sekt-Cocktail mit Orangensaft (Agua de Valencia)");
        assertThat(words.translate("Tinto")).isEqualTo("Rotwein");
        assertThat(words.translate("Pastel de pollo")).isEqualTo("Hähnchenpastete");
    }

    @Test
    void herkunftUndGrundgerichtMitSosse() {
        assertThat(words.translate("青森県産りんごのミルクティー")).isEqualTo("Milchtee mit Apfel aus Aomori");
        assertThat(words.list("ぶっかけうどん 海老と天ぷら")).isEqualTo("Udon mit kräftiger Soße, Garnelen, Tempura");
        assertThat(words.translate("シャブリ[フランス]")).isEqualTo("Chablis");
        assertThat(words.translate("グリ－ンサラダ")).as("falscher Strich").isEqualTo("Salat, grün");
    }

    /** Lesen kann die Schrift kaum jemand: Dann hilft auch, was sicher drin ist – mit „u. a.“. */
    @Test
    void nenntBeiFremderSchriftWasSicherIst() {
        assertThat(words.list("餅入りだるま鍋")).as("unbekanntes Wort").isNull();
        assertThat(words.partial("餅入りだるま鍋")).isEqualTo("Mochi, Eintopf u. a.");
        assertThat(words.partial("天霧のおでん")).isEqualTo("Oden-Eintopf u. a.");
        assertThat(words.partial("ほのかに甘いミルク")).as("„ほのかに“ (leicht) ist kein Krebs").isNull();
        assertThat(words.partial("ご予約の際は牛肉をお選びください")).as("ein Hinweis, kein Gericht").isNull();
        assertThat(words.partial("わさび抜き寿司")).as("„ohne“ ginge verloren").isNull();
        assertThat(words.partial("Pollo al estilo Llorona")).as("lateinische Schrift").isNull();
    }

    /** Ein Ort oder eine Marke darf nicht zur Zutat werden, nur weil der Wortanfang passt. */
    @Test
    void aehnlicheWoerterSindNichtDasselbe() {
        assertThat(words.find("Lombo de pescada Pasaia").unknown()).as("keine „pasas“ (Rosinen)").containsExactly("pasaia");
        assertThat(words.whole("formaggi")).isEqualTo("Käse");
        assertThat(words.find("légumes grillées").known().values()).extracting(DishWords.Word::brief).containsExactly("Gemüse", "vom Grill");
        assertThat(words.list("Corvina com molho de bobó")).isEqualTo("Adlerfisch, Soße, Bobó (Garnelencreme mit Maniok)");
    }
}
