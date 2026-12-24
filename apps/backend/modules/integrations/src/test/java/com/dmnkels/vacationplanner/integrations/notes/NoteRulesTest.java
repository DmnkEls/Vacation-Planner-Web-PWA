package com.dmnkels.vacationplanner.integrations.notes;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Prüfregeln der Nachtaufträge (#112, #115): nur feste Listen, nichts Doppeltes, keine Beschreibung ohne Quelle. */
class NoteRulesTest {

    @Test
    void begruendungWirdAnEinerWortgrenzeGekuerzt() {
        String reason = "Für den Kauf von Eintrittskarten zum Museum oder für kleine Ausgaben an der Küste sind physische Zahlungsmittel oft erforderlich.";
        assertThat(PackingSuggestions.shorten(reason)).hasSizeLessThanOrEqualTo(120).endsWith("Zahlungsmittel oft…");
        assertThat(PackingSuggestions.shorten("Gegen Wind am Meer")).isEqualTo("Gegen Wind am Meer");
    }

    static final ObjectMapper JSON = JsonMapper.builder().build();

    @Test
    void steckbriefNimmtNurBekannteMerkmaleUndOhneQuelleKeineBeschreibung() {
        JsonNode answer = JSON.readTree("""
                {"beschreibung":"Ein alter Tempel mit großem Garten, gegründet im achten Jahrhundert.",
                 "merkmale":["ruhig","instagrammable","ruhig","aussicht"],"dauer":"1–3 h"}
                """);
        JsonNode with = SightProfiles.accept(answer, true, "https://de.wikipedia.org/wiki/X", JSON).orElseThrow();
        assertThat(java.util.stream.StreamSupport.stream(with.path("traits").spliterator(), false).map(JsonNode::asString).toList()).containsExactly("ruhig", "aussicht");
        assertThat(with.path("description").asString()).startsWith("Ein alter Tempel");
        assertThat(with.path("duration").asString()).isEqualTo("1–3 h");

        JsonNode without = SightProfiles.accept(answer, false, null, JSON).orElseThrow();
        assertThat(without.has("description")).isFalse();
    }

    @Test
    void steckbriefOhneBrauchbaresIstLeer() {
        JsonNode answer = JSON.readTree("{\"beschreibung\":\"\",\"merkmale\":[\"teuer\"],\"dauer\":\"ewig\"}");
        assertThat(SightProfiles.accept(answer, true, null, JSON)).isEmpty();
    }

    @Test
    void packvorschlaegeOhneDopplungenZurListe() {
        JsonNode answer = JSON.readTree("""
                {"vorschlaege":[
                  {"sache":"Reiseadapter Typ A","grund":"Steckdosen Typ A"},
                  {"sache":"Sonnencreme","grund":"steht schon drauf"},
                  {"sache":"Regenjacke","grund":"oft Regen"},
                  {"sache":"regenjacke","grund":"doppelt"},
                  {"sache":"X","grund":"zu kurz"}]}
                """);
        JsonNode out = PackingSuggestions.accept(answer, List.of("Sonnencreme LSF 50", "Reiseadapter"), JSON).orElseThrow();
        assertThat(java.util.stream.StreamSupport.stream(out.path("suggestions").spliterator(), false).map(s -> s.path("item").asString()).toList()).containsExactly("Regenjacke");
    }
}
