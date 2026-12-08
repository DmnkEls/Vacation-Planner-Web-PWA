package com.dmnkels.vacationplanner.integrations.names;

import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceNameTranslatorTest {

    /** Sprachmodell-Ersatz: liefert die vorbereitete Antwort oder ist „nicht eingerichtet“. */
    static final class FakeLlm implements TextUnderstanding {
        String answer;
        boolean on = true;

        @Override public boolean available() { return on; }
        @Override public Optional<JsonNode> structured(Task task) {
            return answer == null ? Optional.empty() : Optional.of(JsonMapper.builder().build().readTree(answer));
        }
    }

    final FakeLlm llm = new FakeLlm();
    final PlaceNameTranslator translator = new PlaceNameTranslator(llm, JsonMapper.builder().build());

    @Test
    void uebersetzt_fremde_schrift_in_lateinische_schrift() {
        llm.answer = "{\"name\":\"Ueshima Coffee Store\"}";

        assertThat(translator.translate("上島珈琲店")).contains("Ueshima Coffee Store");
    }

    @Test
    void lateinischer_name_wird_nicht_uebersetzt() {
        llm.answer = "{\"name\":\"Anything\"}";

        assertThat(translator.translate("Café de Flore")).isEmpty();
    }

    @Test
    void antwort_ohne_lateinische_buchstaben_wird_verworfen() {
        llm.answer = "{\"name\":\"上島珈琲店\"}";

        assertThat(translator.translate("上島珈琲店")).isEmpty();
    }

    @Test
    void leere_und_zu_lange_antworten_werden_verworfen() {
        llm.answer = "{\"name\":\"  \"}";
        assertThat(translator.translate("上島珈琲店")).isEmpty();

        llm.answer = "{\"name\":\"" + "x".repeat(130) + "\"}";
        assertThat(translator.translate("上島珈琲店")).isEmpty();
    }

    @Test
    void ohne_modell_oder_ohne_eingabe_gibt_es_nichts() {
        llm.on = false;
        assertThat(translator.translate("上島珈琲店")).isEmpty();

        llm.on = true;
        llm.answer = "{\"name\":\"X\"}";
        assertThat(translator.translate("  ")).isEmpty();
        assertThat(translator.translate(null)).isEmpty();
    }

    @Test
    void langsames_modell_haelt_die_anfrage_nicht_auf_und_liefert_spaeter() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        TextUnderstanding slow = new TextUnderstanding() {
            @Override public boolean available() { return true; }
            @Override public Optional<JsonNode> structured(Task task) {
                try {
                    go.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return Optional.of(JsonMapper.builder().build().readTree("{\"name\":\"Ueshima Coffee Store\"}"));
            }
        };
        PlaceNameTranslator t = new PlaceNameTranslator(slow, JsonMapper.builder().build());
        t.waitFor(Duration.ofMillis(50));

        assertThat(t.translate("上島珈琲店")).isEmpty(); // nach 50 ms noch keine Antwort – die Seite wartet nicht

        go.countDown();
        Optional<String> later = Optional.empty();
        for (int i = 0; i < 100 && later.isEmpty(); i++) {
            Thread.sleep(20);
            later = t.translate("上島珈琲店");
        }
        assertThat(later).contains("Ueshima Coffee Store");
    }
}
