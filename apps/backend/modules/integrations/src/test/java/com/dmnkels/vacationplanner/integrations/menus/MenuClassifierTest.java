package com.dmnkels.vacationplanner.integrations.menus;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Speisekarten Stufe 2 (#111): Das Modell übersetzt und ordnet zu, Wörterbuch und Rückübersetzung entscheiden, was gilt. */
class MenuClassifierTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern LINE = Pattern.compile("(?m)^(\\d+): (.+)$");

    /** Antwortet je Zeile aus {@code answers}; was fehlt, bleibt leer bzw. „keins“. Merkt sich die Aufträge. */
    static final class FakeLlm implements TextUnderstanding {
        final Map<String, String> answers;
        final List<String> prompts = new ArrayList<>();
        boolean down;

        FakeLlm(Map<String, String> answers) {
            this.answers = answers;
        }

        @Override public boolean available() {
            return true;
        }

        @Override public Optional<JsonNode> structured(Task task) {
            prompts.add(task.prompt());
            boolean sorting = task.prompt().startsWith("Ordne");
            ObjectNode result = JSON.createObjectNode();
            Matcher m = LINE.matcher(task.prompt());
            while (m.find()) {
                result.put(m.group(1), answers.getOrDefault((sorting ? "#" : "") + m.group(2), sorting ? MenuClassifier.NONE : ""));
            }
            return Optional.of(result);
        }

        @Override public Optional<JsonNode> structuredOrFail(Task task) {
            if (down) {
                throw new LlmUnavailableException("aus", null);
            }
            return structured(task);
        }
    }

    static List<MenuPrices.PriceLine> menu(String... lines) {
        return Arrays.stream(lines).map(l -> {
            String[] parts = l.split(": ", 2);
            MenuPrices.PriceLine line = MenuPrices.find(parts[parts.length - 1]);
            return new MenuPrices.PriceLine(line.line(), line.amount(), line.currency(), parts.length > 1 ? parts[0] : null);
        }).toList();
    }

    static List<String> shown(FakeLlm llm, String... lines) {
        return new MenuClassifier(llm, JSON).classify(menu(lines)).orElseThrow().stream()
                .map(i -> i.section() + " | " + i.original() + " | " + i.german()).toList();
    }

    @Test
    void zeigtNurGepruefteUebersetzungen() {
        FakeLlm llm = new FakeLlm(Map.of("Pulpo asado", "Gebratener Oktopus", "Conejo frito", "Frittiertes Hähnchen",
                "Queso herreño", "Schmiedekäse", "Schmiedekäse", "queso de forja", "Cordero al estilo pastor", "Lamm nach Hirtenart", "Lamm nach Hirtenart", "Cordero al estilo pastor"));

        assertThat(shown(llm, "Vorspeise: Albóndigas 6 €", "Hauptgericht: Pulpo asado 14 €", "Hauptgericht: Conejo frito 12 €",
                "Vorspeise: Queso herreño 8 €", "Hauptgericht: Cordero al estilo pastor 16 €", "Hauptgericht: La Llorona 9 €")).containsExactly(
                "Vorspeise | Albóndigas | Hackbällchen",                                // steht ganz im Wörterbuch
                "Hauptgericht | Pulpo asado | Gebratener Oktopus",
                "Hauptgericht | Conejo frito | Kaninchen, frittiert",                   // Hähnchen wäre falsch, das Wörterbuch kennt beide Wörter
                "Vorspeise | Queso herreño | ",                                         // Rückübersetzung ergibt etwas anderes
                "Hauptgericht | Cordero al estilo pastor | Lamm nach Hirtenart",       // Rückübersetzung passt
                "Hauptgericht | La Llorona | ");                                        // Eigenname, gar nicht erst gefragt
        assertThat(llm.prompts.get(0)).contains("pulpo = Oktopus", "asado = gebraten").doesNotContain("Albóndigas", "Llorona", "€");
        assertThat(llm.prompts).hasSize(2);
        assertThat(llm.prompts.get(1)).contains("ins Spanische", "Schmiedekäse", "Lamm nach Hirtenart").doesNotContain("Oktopus");
    }

    /** Steht die Übersetzung schon auf der Karte, zählt die – aber nur, wenn sie dasselbe Gericht meint. */
    @Test
    void zweisprachigeZeilen() {
        FakeLlm llm = new FakeLlm(Map.of("Udon noodles in soup", "Udonnudeln in Suppe", "Udon restaurant`s omelette", "Omelett des Udon-Restaurants"));
        assertThat(shown(llm, "Hauptgericht: かけうどん Udon noodles in soup 카케우동 950円", "Hauptgericht: うどん屋さんのだし巻き Udon restaurant`s omelette 950円",
                "Beilage: レモン Meyer lemon 150円", "Beilage: 牛肉 【ダブル 1600円】", "Hauptgericht: 鶏の唐揚げ Lemon 700円")).containsExactly(
                "Hauptgericht | かけうどん Udon noodles in soup 카케우동 | Udonnudeln in Suppe",
                "Hauptgericht | うどん屋さんのだし巻き Udon restaurant`s omelette | Omelett des Udon-Restaurants",
                "Beilage | レモン Meyer lemon | Zitrone",
                "Beilage | 牛肉 ダブル | Rind, doppelt",
                "Hauptgericht | 鶏の唐揚げ Lemon | Hähnchen, frittiert, Zitrone");     // „Lemon“ allein wäre das falsche Gericht
        assertThat(llm.prompts).singleElement().asString().doesNotContain("Meyer");
    }

    /** Eine Webseite bricht „Pechuga Empanada“ um; „Empanada“ allein wären Teigtaschen. */
    @Test
    void kurzeZweiteZeileSetztDenNamenFort() {
        FakeLlm llm = new FakeLlm(Map.of("Potaje de Verduras", "Gemüseeintopf"));
        assertThat(shown(llm, "Hauptgericht: Pechuga – Empanada 12 €", "Vorspeise: Potaje – de Verduras 6 €", "Hauptgericht: Carbonara – huevo, guanciale 11 €")).containsExactly(
                "Hauptgericht | Pechuga – Empanada | Panierte Hähnchenbrust", "Vorspeise | Potaje – de Verduras | Eintopf mit Gemüse",
                "Hauptgericht | Carbonara – huevo, guanciale | Carbonara – Ei, Speck");
    }

    /** Auf zweisprachigen Karten ist die zweite Zeile die Übersetzung, nicht der Rest des Namens. */
    @Test
    void zweiteZeileMitDemselbenGerichtIstEineUebersetzung() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Getraenk: Café – Coffee 3 €", "Beilage: Haricots verts – Green beans 5 €", "Beilage: Riz basmati – Basmati rice 5 €")).containsExactly(
                "Getraenk | Café – Coffee | Kaffee", "Beilage | Haricots verts – Green beans | Grüne Bohnen", "Beilage | Riz basmati – Basmati rice | Basmatireis");
    }

    /** Fällt die Antwort des Modells durch, bleiben die Wörter aus dem Wörterbuch; dasselbe Wort noch einmal hilft niemandem. */
    @Test
    void ohneBrauchbareAntwortZaehltDasWoerterbuch() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Dessert: Mousse de limón 6 €", "Hauptgericht: Solomillo de ternera 19 €", "Hauptgericht: Pollo sin gluten 9 €", "Getraenk: Jack Daniel’s 7 €")).containsExactly(
                "Dessert | Mousse de limón | Mousse, Zitrone", "Hauptgericht | Solomillo de ternera | Rinderfilet", "Hauptgericht | Pollo sin gluten | ",
                "Getraenk | Jack Daniel’s | ");
    }

    /** Bei japanischer Schrift stehen auch die Wörter da, die das Wörterbuch kennt; lateinische Namen kann man lesen. */
    @Test
    void unvollstaendigNurBeiFremderSchrift() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Hauptgericht: 餅入りだるま鍋 980円", "Hauptgericht: Guiso Llorona de ternera 14 €")).containsExactly(
                "Hauptgericht | 餅入りだるま鍋 | Mochi, Eintopf u. a.", "Hauptgericht | Guiso Llorona de ternera | ");
    }

    /** Aus „8,95 € / 12,95 €“ zeigte die App den Preis der halben Portion, ohne es zu sagen. */
    @Test
    void halbePortionStehtAmNamen() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Vorspeise: Albóndigas 1/2 ración 5 €", "Vorspeise: Croquetas media 5 € / ración 9 €", "Hauptgericht: 1/2 pollo asado 8 €")).containsExactly(
                "Vorspeise | Albóndigas | Hackbällchen (halbe Portion)", "Vorspeise | Croquetas | Kroketten", "Hauptgericht | pollo asado | Hähnchen, gebraten (halbe Portion)");
    }

    @Test
    void ungepruefteKlammernFehlen() {
        FakeLlm llm = new FakeLlm(Map.of("手羽先の唐揚げ （ガイトート） 1本", "Frittierte Hähnchenflügel (Gaither) 1 Stück"));
        assertThat(shown(llm, "Hauptgericht: 手羽先の唐揚げ （ガイトート） 1本 300円")).containsExactly("Hauptgericht | 手羽先の唐揚げ （ガイトート） 1本 | Frittierte Hähnchenflügel 1 Stück");
    }

    /** Englische Zeilen einer japanischen Karte gehen zur Prüfung zurück ins Englische. */
    @Test
    void rueckuebersetzungInDieSpracheDerZeile() {
        FakeLlm llm = new FakeLlm(Map.of("Noto fisherman tempura", "Tempura nach Fischerart aus Noto", "Tempura nach Fischerart aus Noto", "Noto fisherman tempura"));
        assertThat(shown(llm, "Hauptgericht: 刺身 900円", "Hauptgericht: 天ぷら 800円", "Hauptgericht: Noto fisherman tempura 900円").getLast())
                .endsWith("| Tempura nach Fischerart aus Noto");
        assertThat(llm.prompts.getLast()).contains("ins Englische");
    }

    @Test
    void weineBleibenWieSieHeissen() {
        FakeLlm llm = new FakeLlm(Map.of("Blanc de blancs de Raventos", "Weißer Weißer von Raventos"));
        assertThat(shown(llm, "Getraenk: DO Valle de la Orotava - Listán Blanco 27 €", "Getraenk: Blanc de blancs de Raventos 29 €", "Getraenk: Vino tinto 4 €"))
                .containsExactly("Getraenk | DO Valle de la Orotava - Listán Blanco | ", "Getraenk | Blanc de blancs de Raventos | ", "Getraenk | Vino tinto | Rotwein");
        assertThat(llm.prompts).as("nichts zu fragen").isEmpty();
    }

    @Test
    void preisKommtAusDerZeileUndNieAusDerAntwort() {
        var items = new MenuClassifier(new FakeLlm(Map.of()), JSON).classify(menu("Dessert: Tarta de queso 6,50 €", "Dessert: 7,00 €")).orElseThrow();
        assertThat(items).singleElement().satisfies(i -> {
            assertThat(i.price()).isEqualByComparingTo(new BigDecimal("6.50"));
            assertThat(i.currency()).isEqualTo("EUR");
        });
    }

    /** Zu einem bloßen „6,95 €“ hatten beide Modelle Gerichte erfunden. */
    @Test
    void ohneNamenKeineFrage() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(new MenuClassifier(llm, JSON).classify(menu("6,95 €", "ab 5 € pro Person"))).isEmpty();
        assertThat(llm.prompts).isEmpty();
    }

    @Test
    void langeBeschreibungenWerdenZurZutatenliste() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Hauptgericht: El huracán – pollo mechado con pimiento verde y cebolla, sin ajo 9,50 €",
                "Hauptgericht: tortilla de trigo a la parrilla rellena de queso, pollo, cebolla y maíz 8 €"))
                .containsExactly("Hauptgericht | El huracán – pollo mechado con pimiento verde y cebolla, sin ajo | El huracán – Hähnchen, Paprika, Zwiebel",
                        "Hauptgericht | tortilla de trigo a la parrilla rellena de queso, pollo, cebolla y maíz | Weizentortilla, Käse, Hähnchen, Zwiebel, Mais");
        assertThat(shown(llm, "Hauptgericht: Cuisse de poulet Label Rouge sauce Clémence, purée – Chicken thigh, mashed potatoes 18 €"))
                .as("langer Name ohne Übersetzung: nur die Zutaten").first().asString().endsWith("| Hähnchenkeule, Kartoffelpüree");
    }

    /** Zweizeilige Namen, Nummern, Anführungszeichen und „unsere“ stehen auf vielen Karten. */
    @Test
    void uebersetztNurDenNamenDesGerichts() {
        FakeLlm llm = new FakeLlm(Map.of("Prego tradicional", "Traditionelles Prego"));
        assertThat(shown(llm, "Hauptgericht: 94. GALINHA COM COGUMELOS, BAMBÚ E ALGAS 8 €", "Vorspeise: Os nossos “peixinhos da horta” 6 €", "Hauptgericht: Prego tradicional 9 €",
                "Vorspeise: Tártaro de atum vermelho do Atlântico – e guindilla fresca de Ibarra 26 €", "Hauptgericht: Bacalhau à Brás 14 €"))
                .containsExactly("Hauptgericht | 94. GALINHA COM COGUMELOS, BAMBÚ E ALGAS | Hähnchen mit Pilzen, Bambussprossen und Algen",
                        "Vorspeise | Os nossos “peixinhos da horta” | Grüne Bohnen im Teigmantel",
                        "Hauptgericht | Prego tradicional | Traditionelles Prego (kleines Steak, oft im Brötchen)",
                        "Vorspeise | Tártaro de atum vermelho do Atlântico – e guindilla fresca de Ibarra | Tatar, Thunfisch, Chili",
                        "Hauptgericht | Bacalhau à Brás | Stockfisch mit Ei und Strohkartoffeln");
    }

    /** „Ensalada Virginia (tomate, cebolla …)“: In der Klammer stehen die Zutaten, auch über einen Umbruch hinweg. */
    @Test
    void zutatenInKlammernUndWiederholteNamen() {
        FakeLlm llm = new FakeLlm(Map.of("Ensalada Virginia", "Virginia-Salat"));
        assertThat(shown(llm, "Vorspeise: Ensalada Virginia (Tomate, cebolla, lechuga, – huevo, atún) 13,95 €", "Vorspeise: Onion Soup – Homemade onion soup 6,50 €"))
                .containsExactly("Vorspeise | Ensalada Virginia (Tomate, cebolla, lechuga, – huevo, atún) | Virginia-Salat – Tomate, Zwiebel, Blattsalat, Ei, Thunfisch",
                        "Vorspeise | Onion Soup – Homemade onion soup | Zwiebelsuppe");
    }

    /** Das Modell fragt die App nur nach 40 Namen je Karte: zuerst nach denen, bei denen das Wörterbuch allein nicht reicht. */
    @Test
    void schwierigeNamenZuerst() {
        List<String> foods = List.of("Pulpo", "Conejo", "Pollo", "Bacalao", "Cordero", "Pato", "Atún", "Salmón", "Calabacín", "Berenjena", "Queso", "Pescado", "Cerdo", "Ternera");
        List<String> lines = new ArrayList<>(foods.stream().flatMap(f -> Stream.of("asado", "ahumado", "frito").map(how -> "Hauptgericht: " + f + " " + how + " 9 €")).toList());
        lines.add("Hauptgericht: Pulpo Abuela Carmen 14 €");
        FakeLlm llm = new FakeLlm(Map.of("Pulpo Abuela Carmen", "Oktopus Abuela Carmen"));
        assertThat(shown(llm, lines.toArray(String[]::new)).getLast()).endsWith("| Oktopus Abuela Carmen");
        assertThat(llm.prompts.getFirst()).contains("1: Pulpo Abuela Carmen");
    }

    /** Die letzte erkannte Überschrift kann viel weiter oben stehen. */
    @Test
    void getraenkeSindKeineHauptgerichte() {
        assertThat(shown(new FakeLlm(Map.of()), "Hauptgericht: Vino tinto 4 €", "Hauptgericht: Couvert 3 €", "Vorspeise: Sake nigiri 5 €", "Hauptgericht: Pollo al whisky 12 €", "Dessert: Café con leche 2 €"))
                .extracting(s -> s.split(" ")[0]).containsExactly("Getraenk", "Beilage", "Vorspeise", "Hauptgericht", "Dessert");
    }

    /** „72 €/kg“: Ohne den Zusatz sähe das nach einem sehr teuren Gericht aus. */
    @Test
    void zeigtWofuerDerPreisGilt() {
        FakeLlm llm = new FakeLlm(Map.of());
        assertThat(shown(llm, "Hauptgericht: Chuletón 72 €/kg", "Hauptgericht: Casa Lola 8,50 € / 100 g", "Getraenk: Albariño 4 €/copa", "Hauptgericht: Paella 19 € por persona"))
                .containsExactly("Hauptgericht | Chuletón | Steak (pro kg)", "Hauptgericht | Casa Lola (pro 100 g) | ", "Getraenk | Albariño (pro Glas) | ",
                        "Hauptgericht | Paella (pro Person) | ");
    }

    @Test
    void deutscheKartenBleibenWieSieSind() {
        FakeLlm llm = new FakeLlm(Map.of("#Forelle blau mit Kartoffeln", "Hauptgericht"));
        assertThat(shown(llm, "Forelle blau mit Kartoffeln 18 €", "Vorspeise: Tomatensuppe mit Basilikum 6 €"))
                .containsExactly("Hauptgericht | Forelle blau mit Kartoffeln | ", "Vorspeise | Tomatensuppe mit Basilikum | ");
        assertThat(llm.prompts).singleElement().asString().startsWith("Ordne");
    }

    /** Rubrik: Überschrift der Karte, dann das wichtigste Wort, dann das Modell – mit der geprüften Übersetzung. */
    @Test
    void rubrikVonDerKarteVorDemModell() {
        FakeLlm llm = new FakeLlm(Map.of("Pollo asado", "Gebratenes Hähnchen", "#Gebratenes Hähnchen", "Hauptgericht",
                "Pulpo a la plancha", "Gegrillter Oktopus", "#Precio de la terraza", "keins"));
        assertThat(shown(llm, "Beilage: Ensalada verde 4 €", "Ensalada de pollo 7 €", "Pollo asado 11 €", "Pulpo a la plancha 14 €", "Precio de la terraza 1 €"))
                .extracting(s -> s.substring(0, s.lastIndexOf(" | "))).containsExactly("Beilage | Ensalada verde", "Vorspeise | Ensalada de pollo", "Hauptgericht | Pollo asado",
                        "Hauptgericht | Pulpo a la plancha");                           // Zutat bekannt, also trotz „keins“ ein Gericht
        assertThat(llm.prompts.get(llm.prompts.size() - 1)).doesNotContain("Ensalada");
    }

    @Test
    void ladenOderPreislisteIstKeineKarte() {
        assertThat(shown(new FakeLlm(Map.of()), "Camiseta talla L 15 €", "Taza con logo 9 €", "Llavero 4 €", "Bolsa grande 3 €", "Gorra 12 €")).isEmpty();
    }

    @Test
    void ausfallDesModellsIstKeinErgebnis() {
        FakeLlm llm = new FakeLlm(Map.of());
        llm.down = true;
        assertThatThrownBy(() -> shown(llm, "Pulpo a la plancha 14 €")).isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void erkenntDieSpracheDerKarte() {
        assertThat(MenuClassifier.language(List.of("Pollo con arroz", "Tarta de limón"))).isEqualTo("Spanische");
        assertThat(MenuClassifier.language(List.of("Insalata di mare", "Torta della nonna"))).isEqualTo("Italienische");
        assertThat(MenuClassifier.language(List.of("チキンのサラダ", "COFFEE"))).isEqualTo("Japanische");
        assertThat(MenuClassifier.language(List.of("Forelle mit Kartoffeln", "Apfelkuchen"))).isEqualTo("Deutsche");
        assertThat(MenuClassifier.language(List.of("Espresso"))).isNull();
    }

    @Test
    void vergleichtRueckuebersetzungen() {
        assertThat(MenuClassifier.similar("Cordero al estilo pastor", "cordero estilo pastor")).isTrue();
        assertThat(MenuClassifier.similar("Queso herreño", "queso de forja")).isFalse();
        assertThat(MenuClassifier.similar("海老天丼", "海老天丼")).isTrue();
        assertThat(MenuClassifier.similar("海老天丼", "鶏の唐揚げ")).isFalse();
    }
}
