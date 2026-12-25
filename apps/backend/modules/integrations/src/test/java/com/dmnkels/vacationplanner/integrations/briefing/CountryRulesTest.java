package com.dmnkels.vacationplanner.integrations.briefing;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** Verhaltensregeln (#113): ganze Sätze aus Wikivoyage im Wortlaut, das Modell nennt nur Nummern. */
class CountryRulesTest {

    static final ObjectMapper JSON = JsonMapper.builder().build();

    @Test
    void nimmtNurSaetzeDieFuerSichStehenUndEineRegelNennen() {
        String article = """
                == Sicherheit ==
                Man sollte nachts nicht allein durch den Hafen gehen, sagt der Reiseführer.
                == Regeln und Respekt ==
                Die Leute sind freundlich und reden gern über das Wetter in ihrer Stadt.
                Beim Betreten einer Wohnung werden immer die Schuhe ausgezogen. Das gilt auch für Kinder und Gäste, die nur kurz bleiben.
                === Kleidung ===
                In Kirchen sollten Schultern und Knie bedeckt sein. Wer das Verbot missachtet, muss bis zu 50 Euro Strafe zahlen und den Ort verlassen.
                Dieser Brauch sollte unbedingt beachtet werden, sagen die Einheimischen.
                Unter vielen Familien auf dem Land gilt es als verpönt.
                == Verkehrsregeln ==
                Radfahrer müssen auf der Straße immer einen Helm tragen, auch auf kurzen Wegen.
                """;
        assertThat(RuleSentences.of(article)).containsExactly("Beim Betreten einer Wohnung werden immer die Schuhe ausgezogen.",
                "In Kirchen sollten Schultern und Knie bedeckt sein.");
        assertThat(RuleSentences.of("Kein Abschnitt dazu.")).isEmpty();
    }

    @Test
    void regelnFuerEineZeitOderGruppeFehlenWeilDerZusammenhangFehlt() {
        assertThat(RuleSentences.of("""
                == Regeln und Respekt ==
                In Moscheen müssen Schultern und Knie bedeckt sein.
                === Verhalten im Ramadan ===
                Tagsüber sollte man in der Öffentlichkeit weder essen noch trinken.
                === Frauen unterwegs ===
                ==== Verhalten auf der Straße ====
                Direkten Blickkontakt zu Männern sollte man auf der Straße vermeiden.
                === Fotografieren ===
                Menschen sollte man vor einem Foto immer um Erlaubnis bitten.
                """)).containsExactly("In Moscheen müssen Schultern und Knie bedeckt sein.", "Menschen sollte man vor einem Foto immer um Erlaubnis bitten.");
    }

    @Test
    void nummernWerdenZuSaetzenImWortlaut() {
        List<String> sentences = List.of("Satz eins.", "Satz zwei.", "Satz drei.");
        JsonNode out = CountryRules.accept(JSON.readTree("{\"nummern\":[3,1,3,9,0]}"), sentences, JSON).orElseThrow();
        assertThat(StreamSupport.stream(out.path("rules").spliterator(), false).map(JsonNode::asString)).containsExactly("Satz eins.", "Satz drei.");
        assertThat(CountryRules.accept(JSON.readTree("{\"nummern\":[7]}"), sentences, JSON)).isEmpty();
    }

    @Test
    void wenigeSaetzeKommenOhneModellAlle() {
        Briefing.Rules rules = new CountryRules(null, null, JSON).forCountry("XX", List.of("Satz eins.", "Satz zwei."),
                new Briefing.Attribution("X", "de", "https://de.wikivoyage.org/wiki/X", "CC BY-SA 4.0"));
        assertThat(rules.items()).containsExactly("Satz eins.", "Satz zwei.");
        assertThat(rules.sourceUrl()).isEqualTo("https://de.wikivoyage.org/wiki/X");
        assertThat(new CountryRules(null, null, JSON).forCountry("XX", List.of(), null)).isNull();
    }
}
