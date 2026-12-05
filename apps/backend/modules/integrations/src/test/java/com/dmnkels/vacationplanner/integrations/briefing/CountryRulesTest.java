package com.dmnkels.vacationplanner.integrations.briefing;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Verhaltensregeln (#113): höchstens fünf, ohne Ziffern – Zahlen kommen nie aus dem Modell. */
class CountryRulesTest {

    @Test
    void verwirftZahlenKurzesUndDopplungen() {
        var json = JsonMapper.builder().build();
        JsonNode answer = json.readTree("""
                {"regeln":["Schuhe vor dem Betreten von Wohnungen ausziehen.","Notruf 110 wählen.","kurz",
                  "Schuhe vor dem Betreten von Wohnungen ausziehen.","In Zügen leise telefonieren oder gar nicht."]}
                """);
        JsonNode out = CountryRules.accept(answer, json).orElseThrow();
        assertThat(java.util.stream.StreamSupport.stream(out.path("rules").spliterator(), false).map(JsonNode::asString).toList()).containsExactly(
                "Schuhe vor dem Betreten von Wohnungen ausziehen.", "In Zügen leise telefonieren oder gar nicht.");
    }
}
