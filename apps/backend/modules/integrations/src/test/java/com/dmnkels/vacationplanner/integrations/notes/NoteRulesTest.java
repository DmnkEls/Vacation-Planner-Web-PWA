package com.dmnkels.vacationplanner.integrations.notes;

import com.dmnkels.vacationplanner.integrations.llm.LlmUnavailableException;
import com.dmnkels.vacationplanner.integrations.llm.TextUnderstanding;
import com.dmnkels.vacationplanner.integrations.notes.PackingSuggestions.PackingSuggestion;
import com.dmnkels.vacationplanner.integrations.wiki.WikiSummary;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hintergrundaufträge (#112, #115): Fakten kommen aus Reisedaten und Wikipedia, das Modell ordnet nur zu oder übersetzt. */
class NoteRulesTest {

    static final ObjectMapper JSON = JsonMapper.builder().build();

    /** Modell-Ersatz: merkt sich die Frage und gibt die vorbereitete Antwort. */
    static final class FakeLlm implements TextUnderstanding {
        String answer;
        Task asked;

        @Override public boolean available() { return true; }
        @Override public Optional<JsonNode> structured(Task task) {
            asked = task;
            if (answer == null) {
                throw new LlmUnavailableException("aus", null);
            }
            return Optional.of(JSON.readTree(answer));
        }
    }

    static List<String> items(List<PackingSuggestion> list) {
        return list.stream().map(PackingSuggestion::item).toList();
    }

    static List<PackingSuggestion> pack(String destination, Integer nights, String climate, Map<String, String> kinds, String... existing) {
        return PackingCatalog.suggest(PackingCatalog.trip(destination, nights, climate), kinds, List.of(existing), 8);
    }

    // --- Packliste

    @Test
    void packlisteAusKlimaUndLandMitDenEchtenZahlenAlsGrund() {
        List<PackingSuggestion> cold = pack("Osaka, Japan", 9, "tagsüber 9 °C, nachts 1 °C, Regen an 4 von 10 Tagen", Map.of());
        assertThat(items(cold)).containsExactly("Reiseadapter Typ A", "Regenjacke", "Warme Jacke", "Mütze, Schal und Handschuhe", "Regenschirm", "Reisewaschmittel");
        assertThat(cold.get(0).reason()).isEqualTo("Japan: Steckdosen Typ A und B");
        assertThat(cold.get(1).reason()).isEqualTo("Im Schnitt Regen an 4 von 10 Tagen");
        assertThat(cold.get(2).reason()).isEqualTo("Im Schnitt tagsüber 9 °C, nachts 1 °C");
    }

    @Test
    void keinAdapterWoDeutscheSteckerPassenUndKeinRegenOhneRegen() {
        assertThat(items(pack("Valencia, Spanien", 5, "tagsüber 27 °C, nachts 19 °C, Regen an 0 von 6 Tagen", Map.of())))
                .containsExactly("Sonnencreme", "Sonnenbrille", "Sonnenhut", "Trinkflasche");
        assertThat(items(pack("London, Vereinigtes Königreich", 3, "", Map.of()))).containsExactly("Reiseadapter Typ G");
        assertThat(pack("Irgendwo", null, null, Map.of())).as("nichts bekannt, nichts behauptet").isEmpty();
    }

    @Test
    void aktivitaetenBringenIhreSachenMitUndDerTitelStehtImGrund() {
        List<PackingSuggestion> list = pack("Antalya, Türkei", 4, "", Map.of("Strandtag in der Bucht", "baden"));
        assertThat(list).containsExactly(new PackingSuggestion("Badesachen", "Für „Strandtag in der Bucht“"),
                new PackingSuggestion("Großes Handtuch", "Für „Strandtag in der Bucht“"));
        assertThat(items(pack("Bangkok, Thailand", 4, "", Map.of("Tempelrundgang", "tempel")))).contains("Leichtes Tuch", "Schuhe zum schnellen Ausziehen");
        assertThat(items(pack("Kyoto, Japan", 4, "", Map.of("Tempelrundgang", "tempel")))).as("bedeckte Schultern verlangt dort niemand")
                .contains("Schuhe zum schnellen Ausziehen").doesNotContain("Leichtes Tuch");
        assertThat(pack("Wien, Österreich", 4, "", Map.of("Bahnfahrt", "anderes", "Kunsthalle", "museum"))).isEmpty();
        assertThat(items(pack("Wien, Österreich", 4, "", Map.of("Abend in der Staatsoper", "ausgehen")))).containsExactly("Schicke Kleidung");
        assertThat(pack("Wien, Österreich", 4, "", Map.of("Ausflug mit Anbieter", "ausgehen"))).as("Zuordnung ohne Beleg im Titel").isEmpty();
    }

    @Test
    void wasAufDerListeStehtKommtNichtNochEinmalUndEsBleibtBeiAcht() {
        assertThat(items(pack("Osaka, Japan", 2, "tagsüber 9 °C, nachts 4 °C, Regen an 4 von 10 Tagen", Map.of(), "reiseadapter", "Regenjacke (blau)")))
                .containsExactly("Warme Jacke", "Regenschirm");
        assertThat(pack("Osaka, Japan", 20, "tagsüber 2 °C, nachts -4 °C, Regen an 9 von 10 Tagen",
                Map.of("Skitag", "ski", "Zeltplatz", "camping", "Segeltörn", "boot", "Bergtour", "wandern"))).hasSize(8);
    }

    @Test
    void langerTitelWirdAnEinerWortgrenzeGekuerzt() {
        assertThat(PackingCatalog.shorten("Ganz langer Ausflug zum Wasserfall mit anschließendem Picknick am See (bei Sonne)"))
                .isEqualTo("Ganz langer Ausflug zum Wasserfall mit anschließendem…");
    }

    @Test
    void modellOrdnetNurZuUndUnbekannteArtenZaehlenAlsUnklar() {
        FakeLlm llm = new FakeLlm();
        llm.answer = "{\"1\":\"tempel\",\"2\":\"raumfahrt\"}";
        JsonNode input = JSON.readTree("{\"destination\":\"Kyoto, Japan\",\"activities\":[\"Großer Schrein\",\"Mondflug\",\"Ohne Antwort\"]}");

        JsonNode out = new PackingSuggestions(null, llm, JSON).make(input).orElseThrow();

        assertThat(StreamSupport.stream(out.path("kinds").spliterator(), false).map(JsonNode::asString)).containsExactly("tempel", "anderes", "anderes");
        assertThat(llm.asked.prompt()).contains("1: Großer Schrein", "- tempel: Tempel, Schrein, Moschee");
        llm.answer = null;
        assertThatThrownBy(() -> new PackingSuggestions(null, llm, JSON).make(input)).as("Ausfall ist kein leeres Ergebnis").isInstanceOf(LlmUnavailableException.class);
    }

    // --- Steckbriefe

    static WikiSummary summary(String language, String extract) {
        return new WikiSummary("Q1", "Ort", extract, language, "https://" + language + ".wikipedia.org/wiki/Ort", 3, "CC BY-SA 4.0");
    }

    static List<String> traits(JsonNode profile) {
        return StreamSupport.stream(profile.path("traits").spliterator(), false).map(JsonNode::asString).toList();
    }

    @Test
    void steckbriefMitWikipediaImWortlaut() {
        JsonNode p = SightProfiles.profile("Museum", summary("de", "Das Uhrenmuseum ist ein Museum in Beispielstadt. Es zeigt 300 Uhren."), JSON).orElseThrow();
        assertThat(p.path("description").asString()).isEqualTo("Das Uhrenmuseum ist ein Museum in Beispielstadt. Es zeigt 300 Uhren.");
        assertThat(traits(p)).containsExactly("regentag");
        assertThat(p.path("duration").asString()).isEqualTo("1–3 h");
        assertThat(p.path("sourceUrl").asString()).isEqualTo("https://de.wikipedia.org/wiki/Ort");
    }

    @Test
    void englischerArtikelGehtInDieUebersetzungUndOhneArtikelGibtEsKeineBeschreibung() {
        JsonNode english = SightProfiles.profile("Aquarium", summary("en", "The Blue House is an aquarium in Exampletown."), JSON).orElseThrow();
        assertThat(english.has("description")).isFalse();
        assertThat(english.path("translate").asString()).isEqualTo("Q1");
        assertThat(traits(english)).containsExactly("regentag", "familie");

        JsonNode without = SightProfiles.profile("Aussichtspunkt", null, JSON).orElseThrow();
        assertThat(without.has("description")).isFalse();
        assertThat(traits(without)).containsExactly("aussicht");
        assertThat(SightProfiles.profile("Natur", null, JSON)).as("nichts bekannt, kein Steckbrief").isEmpty();
    }

    @Test
    void merkmaleNurWennRubrikOderTextSieHergeben() {
        assertThat(SightTraits.of("Tempel, Kirche, Schrein", "Die Kirche St. Anna ist eine Kirche am Markt.")).isEmpty();
        assertThat(SightTraits.of("Park, Garten", "Der Waldgarten ist ein ruhiger Garten am Stadtrand.")).containsExactly("ruhig");
        assertThat(SightTraits.of("Natur", "Die Bucht liegt am Stillen Ozean.")).isEmpty();
        assertThat(SightTraits.of("Museum", "Das Dorf ist ein Freilichtmuseum.")).as("nichts für Regentage").isEmpty();
        assertThat(SightTraits.of("Historischer Ort", "Das Haus entstand in der Epoche des romantischen Stils.")).isEmpty();
        assertThat(SightTraits.duration("Historischer Ort", "Schloss Beispiel ist ein Schloss am See.")).isEqualTo("1–3 h");
        assertThat(SightTraits.duration("Sehenswürdigkeit", "")).isNull();
    }

    // --- Übersetzung

    @Test
    void uebersetzungMussDieselbenZahlenHabenUndDeutschSein() {
        String english = "The museum was opened in 1987 and has 12,500 objects.";
        assertThat(TextTranslations.faithful(english, "Das Museum wurde 1987 eröffnet und hat 12.500 Objekte.")).isTrue();
        assertThat(TextTranslations.faithful(english, "Das Museum wurde 1978 eröffnet und hat 12.500 Objekte.")).as("andere Zahl").isFalse();
        assertThat(TextTranslations.faithful(english, "Museum, 1987, 12.500.")).as("halb verschluckt").isFalse();
        assertThat(TextTranslations.faithful(english, english)).as("gar nicht übersetzt").isFalse();
    }
}
