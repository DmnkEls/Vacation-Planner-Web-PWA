package com.dmnkels.vacationplanner.packing.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PackingTemplateTest {

    final UUID owner = UUID.randomUUID();

    @Test
    void createCleansTheName() {
        assertThat(PackingTemplate.create(UUID.randomUUID(), owner, "  Wochenendtrip\n am  See ").name())
                .isEqualTo("Wochenendtrip am See");
    }

    @Test
    void createRejectsBlankAndTooLongNames() {
        assertThatThrownBy(() -> PackingTemplate.create(UUID.randomUUID(), owner, "  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PackingTemplate.create(UUID.randomUUID(), owner, "x".repeat(81)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void itemsKeepTheirOrderAndStartAtZero() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping")
                .withItem("Zelt").withItem("Schlafsack");

        assertThat(template.texts()).containsExactly("Zelt", "Schlafsack");
        assertThat(template.items()).extracting(PackingTemplateItem::position).containsExactly(0, 1);
    }

    @Test
    void theSameTextStandsOnlyOnce() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping").withItem("Zelt");

        assertThatThrownBy(() -> template.withItem(" zelt "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("schon");
    }

    @Test
    void withTextsSkipsDuplicatesInsteadOfFailing() {
        // Beim Ableiten aus einer Packliste darf derselbe Text doppelt vorkommen.
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping")
                .withTexts(List.of("Zelt", "zelt", "Schlafsack"));

        assertThat(template.texts()).containsExactly("Zelt", "Schlafsack");
    }

    @Test
    void removingAnItemClosesTheGap() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping")
                .withItem("Zelt").withItem("Schlafsack").withItem("Lampe");
        UUID middle = template.items().get(1).id();

        PackingTemplate removed = template.withoutItem(middle);

        assertThat(removed.texts()).containsExactly("Zelt", "Lampe");
        assertThat(removed.items()).extracting(PackingTemplateItem::position).containsExactly(0, 1);
        assertThatThrownBy(() -> removed.withoutItem(middle))
                .isInstanceOf(PackingTemplateItemNotFoundException.class);
    }

    @Test
    void renamingKeepsTheOrderAndForbidsDuplicates() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping")
                .withItem("Zelt").withItem("Schlafsack");
        UUID first = template.items().get(0).id();

        PackingTemplate renamed = template.withItemText(first, "  Kleines  Zelt ");
        assertThat(renamed.texts()).containsExactly("Kleines Zelt", "Schlafsack");

        assertThatThrownBy(() -> renamed.withItemText(first, "schlafsack"))
                .isInstanceOf(IllegalArgumentException.class);
        // Derselbe Eintrag mit anderer Schreibweise seines eigenen Textes ist in Ordnung
        assertThat(renamed.withItemText(first, "KLEINES ZELT").items().get(0).text()).isEqualTo("KLEINES ZELT");
    }

    @Test
    void reorderNeedsEveryItemExactlyOnce() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping")
                .withItem("Zelt").withItem("Schlafsack").withItem("Lampe");
        UUID zelt = template.items().get(0).id();
        UUID schlafsack = template.items().get(1).id();
        UUID lampe = template.items().get(2).id();

        PackingTemplate reordered = template.reordered(List.of(lampe, zelt, schlafsack));
        assertThat(reordered.texts()).containsExactly("Lampe", "Zelt", "Schlafsack");
        assertThat(reordered.items()).extracting(PackingTemplateItem::position).containsExactly(0, 1, 2);

        assertThatThrownBy(() -> template.reordered(List.of(zelt, schlafsack)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> template.reordered(List.of(zelt, zelt, lampe)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> template.reordered(List.of(zelt, schlafsack, UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTemplateHoldsAtMostAHundredItems() {
        PackingTemplate growing = PackingTemplate.create(UUID.randomUUID(), owner, "Viele");
        for (int i = 0; i < PackingTemplate.MAX_ITEMS; i++) {
            growing = growing.withItem("Ding " + i);
        }
        PackingTemplate full = growing;

        assertThatThrownBy(() -> full.withItem("Ding 1000"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("100");
    }

    @Test
    void renameKeepsTheItems() {
        PackingTemplate template = PackingTemplate.create(UUID.randomUUID(), owner, "Camping").withItem("Zelt");

        assertThat(template.withName("  Festival ").name()).isEqualTo("Festival");
        assertThat(template.withName("Festival").texts()).containsExactly("Zelt");
    }
}
