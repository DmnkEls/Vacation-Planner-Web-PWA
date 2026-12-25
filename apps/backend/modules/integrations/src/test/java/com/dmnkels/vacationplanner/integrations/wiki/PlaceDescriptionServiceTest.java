package com.dmnkels.vacationplanner.integrations.wiki;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceDescriptionServiceTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void introIsTextBeforeFirstSectionAndKeepsTitle() throws Exception {
        String raw = """
                {"query":{"pages":{"123":{"title":"Lisboa Castle","extract":"Das Castelo de São Jorge ist eine Burg über der Altstadt von Lissabon mit weiter Aussicht.\\n\\n== Verkehr ==\\nTram 28 hält nahe."}}}}
                """;

        Optional<PlaceDescriptionService.Intro> intro = PlaceDescriptionService.introOf(json.readTree(raw), "Castelo");

        assertThat(intro).isPresent();
        assertThat(intro.get().text()).startsWith("Das Castelo").doesNotContain("Verkehr");
        assertThat(intro.get().title()).isEqualTo("Lisboa Castle");
    }

    @Test
    void missingPageGivesNothing() throws Exception {
        String raw = "{\"query\":{\"pages\":{\"-1\":{\"title\":\"Nix\",\"missing\":\"\"}}}}";

        assertThat(PlaceDescriptionService.introOf(json.readTree(raw), "Nix")).isEmpty();
    }

    @Test
    void tagSentenceUsesCategoryAndCity() {
        assertThat(PlaceDescriptionService.tagSentence("Kirche Santa Maria", "Kirche", "Porto"))
                .isEqualTo("Kirche Santa Maria ist ein Ort der Kategorie „Kirche“ in Porto. Mehr ist nicht bekannt.");
        assertThat(PlaceDescriptionService.tagSentence("Jardim da Estrela", "Park, Garten", null))
                .isEqualTo("Jardim da Estrela ist ein Ort der Kategorie „Park, Garten“. Mehr ist nicht bekannt.");
        assertThat(PlaceDescriptionService.tagSentence("Parkanlage", null, " "))
                .isEqualTo("Parkanlage ist ein Ort. Mehr ist nicht bekannt.");
    }
}
