package com.dmnkels.vacationplanner.integrations.names;

import com.dmnkels.vacationplanner.integrations.wiki.WikiClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Ortsnamen aus Wikidata (#146-Folge): nur genaue Treffer mit lesbarer Bezeichnung. */
class WikidataNamesTest {

    final Map<String, String> answers = new HashMap<>();
    final List<String> asked = new ArrayList<>();
    final WikidataNames names = new WikidataNames(new WikiClient("https://wd.test", "https://%s.wp.test/", "https://%s.wv.test", "vp/test") {
        @Override public String search(String language, String name) {
            asked.add(language + " " + name);
            return "{\"search\":[" + answers.getOrDefault(name, "") + "]}";
        }
    }, JsonMapper.builder().build());

    static String hit(String label, String match, String description) {
        return "{\"label\":\"" + label + "\",\"match\":{\"text\":\"" + match + "\"},\"description\":\"" + description + "\"}";
    }

    @Test
    void nimmtDenErstenGenauenTrefferMitLesbarerBezeichnung() {
        answers.put("例の塔", hit("例の塔の歌", "例の塔の歌", "Lied") + "," + hit("Beispielturm (Begriff)", "例の塔", "Wikimedia-Begriffsklärungsseite")
                + "," + hit("例の塔", "例の塔", "Album") + "," + hit("Beispielturm", "例の塔", "Turm"));

        assertThat(names.find("例の塔")).contains("Beispielturm");
        assertThat(names.find("別の塔")).as("kein genauer Treffer").isEmpty();
    }

    @Test
    void filialeAusKetteUndOrt() {
        answers.put("例麺", hit("Reimen", "例麺", "Kette"));
        answers.put("例町", hit("Reicho", "例町", "Stadtteil"));

        assertThat(names.find("例麺 例町店")).contains("Reimen Reicho");
        assertThat(names.find("例麺 本店")).as("本店 ist das Stammhaus, kein Ort").contains("Reimen");
        assertThat(names.find("例麺 謎町店")).as("unbekannter Ort bleibt weg").contains("Reimen");
    }

    @Test
    void fragtInDerSpracheDerSchrift() {
        assertThat(WikidataNames.languages("すし 例")).containsExactly("ja");
        assertThat(WikidataNames.languages("例")).containsExactly("ja", "zh");
        assertThat(WikidataNames.languages("Музей")).startsWith("ru");
        assertThat(WikidataNames.languages("Museum")).isEmpty();
        assertThat(names.find("例")).as("ein einzelnes Zeichen sagt zu wenig").isEmpty();
        assertThat(asked).isEmpty();
    }

    @Test
    void lesbarIstNurLateinischeSchrift() {
        assertThat(WikidataNames.readable("Sensō-ji (Asakusa)")).isTrue();
        assertThat(WikidataNames.readable("Tsukiji 場外")).isFalse();
        assertThat(WikidataNames.readable("2024")).isFalse();
    }
}
