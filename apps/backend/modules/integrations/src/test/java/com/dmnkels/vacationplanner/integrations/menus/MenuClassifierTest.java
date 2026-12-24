package com.dmnkels.vacationplanner.integrations.menus;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Prüfregeln für Antworten des Sprachmodells (#111): nur Gültiges übernehmen, Preise nie aus dem Modell. */
class MenuClassifierTest {

    static final List<MenuPrices.PriceLine> LINES = List.of(
            new MenuPrices.PriceLine("Pizza Margherita 9,50 €", new BigDecimal("9.50"), "EUR"),
            new MenuPrices.PriceLine("Tiramisu 6 €", new BigDecimal("6"), "EUR"));

    @Test
    void verwirftUngueltigesUndUebernimmtPreisAusDerZeile() {
        var answer = JsonMapper.builder().build().readTree("""
                {"eintraege":[
                  {"zeile":1,"rubrik":"Hauptgericht","deutsch":"Pizza Margherita","preis":1},
                  {"zeile":1,"rubrik":"Dessert","deutsch":"doppelt"},
                  {"zeile":2,"rubrik":"Kuchen","deutsch":"falsche Rubrik"},
                  {"zeile":3,"rubrik":"Dessert","deutsch":"gibt es nicht"},
                  {"zeile":2,"rubrik":"Dessert","deutsch":"  "}]}
                """);
        List<MenuClassifier.MenuItem> items = MenuClassifier.accept(answer, LINES);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).price()).isEqualByComparingTo("9.50");
        assertThat(items.get(0).original()).isEqualTo("Pizza Margherita 9,50 €");
        assertThat(items.get(0).section()).isEqualTo("Hauptgericht");
    }

    /** Zu einem bloßen „6,95 €“ hatten beide Modelle Gerichte erfunden. */
    @Test
    void fragtNichtNachZeilenOhneNamen() {
        List<String> prompts = new java.util.ArrayList<>();
        var llm = new com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding() {
            @Override public boolean available() { return true; }
            @Override public java.util.Optional<tools.jackson.databind.JsonNode> structured(Task task) {
                prompts.add(task.prompt());
                return java.util.Optional.of(JsonMapper.builder().build().readTree(
                        "{\"eintraege\":[{\"zeile\":1,\"rubrik\":\"Dessert\",\"deutsch\":\"Tiramisu\"},{\"zeile\":2,\"rubrik\":\"Dessert\",\"deutsch\":\"Käseplatte\"}]}"));
            }
            @Override public java.util.Optional<tools.jackson.databind.JsonNode> structuredOrFail(Task task) { return structured(task); }
        };
        MenuClassifier classifier = new MenuClassifier(llm, JsonMapper.builder().build());
        var bare = new MenuPrices.PriceLine("6,95€", new BigDecimal("6.95"), "EUR");

        assertThat(classifier.classify(List.of(bare))).isEmpty();
        assertThat(prompts).isEmpty();
        assertThat(classifier.classify(List.of(bare, LINES.get(1))).orElseThrow()).singleElement()
                .satisfies(i -> assertThat(i.original()).isEqualTo("Tiramisu 6 €"));
        assertThat(prompts.get(0)).contains("1: Tiramisu 6 €").doesNotContain("6,95");
    }

    @Test
    void kuerztLangeNamen() {
        var answer = JsonMapper.builder().build().readTree(
                "{\"eintraege\":[{\"zeile\":2,\"rubrik\":\"Dessert\",\"deutsch\":\"" + "x".repeat(200) + "\"}]}");
        assertThat(MenuClassifier.accept(answer, LINES).get(0).german()).hasSize(81).endsWith("…");
    }
}
