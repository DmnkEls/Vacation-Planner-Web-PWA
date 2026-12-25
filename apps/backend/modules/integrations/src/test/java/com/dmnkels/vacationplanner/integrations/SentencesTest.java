package com.dmnkels.vacationplanner.integrations;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Sätze trennen, ohne an Abkürzungen, Ordnungszahlen und Klammern zu brechen. */
class SentencesTest {

    @Test
    void abkuerzungenUndOrdnungszahlenBeendenKeinenSatz() {
        assertThat(Sentences.of("Die Kirche St. Anna stammt aus dem 18. Jahrhundert. Sie hat z. B. Zwei Türme. Der Bau war 1789 fertig! Heute gehört sie der Stadt."))
                .containsExactly("Die Kirche St. Anna stammt aus dem 18. Jahrhundert.", "Sie hat z. B. Zwei Türme.", "Der Bau war 1789 fertig!",
                        "Heute gehört sie der Stadt.");
        assertThat(Sentences.of("Der Gast zahlt die Rechnung incl. Transport. Mehr nicht.")).hasSize(2);
    }

    @Test
    void klammernBleibenZusammenUndZeilenumbruchTrennt() {
        assertThat(Sentences.of("Der Park (früher ein Garten. Dann ein Feld) ist groß. Er ist schön.\nEintritt frei"))
                .containsExactly("Der Park (früher ein Garten. Dann ein Feld) ist groß.", "Er ist schön.", "Eintritt frei");
    }

    @Test
    void ersteSaetzeImmerGanz() {
        String text = "Der Turm ist hoch. Er steht am Fluss. Von oben sieht man weit.";
        assertThat(Sentences.first(text, 40)).isEqualTo("Der Turm ist hoch. Er steht am Fluss.");
        assertThat(Sentences.first(text, 5)).as("der erste Satz kommt immer ganz").isEqualTo("Der Turm ist hoch.");
    }

    @Test
    void raeumtTrennzeichenUndLeerzeichenAuf() {
        assertThat(Sentences.clean(" Muse\u00ADum\u00A0 für  Kunst\n")).isEqualTo("Museum für Kunst");
    }
}
