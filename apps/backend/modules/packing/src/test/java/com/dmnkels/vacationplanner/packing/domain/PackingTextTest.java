package com.dmnkels.vacationplanner.packing.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PackingTextTest {

    @Test
    void cleanTrimsAndJoinsLines() {
        assertThat(PackingText.clean("  Sonnen\tcreme \n LSF 50 ")).isEqualTo("Sonnen creme LSF 50");
    }

    @Test
    void cleanRejectsEmptyAndBlankText() {
        assertThatThrownBy(() -> PackingText.clean(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PackingText.clean("   \n\t")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("leer");
    }

    @Test
    void cleanAcceptsExactlyTheMaximumAndRejectsOneMore() {
        String max = "x".repeat(PackingText.MAX_LENGTH);
        assertThat(PackingText.clean(max)).hasSize(PackingText.MAX_LENGTH);
        assertThatThrownBy(() -> PackingText.clean(max + "x")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(PackingText.MAX_LENGTH));
    }

    @Test
    void lengthIsCheckedAfterTrimming() {
        String padded = "  " + "x".repeat(PackingText.MAX_LENGTH) + "  ";
        assertThat(PackingText.clean(padded)).hasSize(PackingText.MAX_LENGTH);
    }

    @Test
    void sameIgnoresCaseAndExtraSpaces() {
        assertThat(PackingText.same("Reisepass", "  reisepass ")).isTrue();
        assertThat(PackingText.same("Lade kabel", "lade   KABEL")).isTrue();
        assertThat(PackingText.same("Reisepass", "Personalausweis")).isFalse();
        assertThat(PackingText.same(null, "")).isTrue();
        assertThat(PackingText.key(null)).isEmpty();
    }
}
