package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScanRowsTest {

    private static final String HEAD = "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n";

    private static String word(int block, int line, int left, int top, int width, String text) {
        return "5\t1\t" + block + "\t1\t" + line + "\t1\t" + left + "\t" + top + "\t" + width + "\t20\t95\t" + text + "\n";
    }

    @Test
    void spaltenEinerTabelleWerdenZeilen() {
        // Tesseract liest erst die linke Spalte ganz, dann die rechte
        String tsv = HEAD + word(1, 1, 10, 100, 80, "Mo,") + word(1, 1, 95, 100, 60, "14.06.") + word(1, 2, 10, 140, 80, "Di, 15.06.")
                + word(2, 1, 400, 103, 90, "Palma") + word(2, 1, 500, 103, 50, "18:00") + word(2, 2, 400, 142, 90, "Marseille");

        assertThat(ScanRows.of(tsv).lines()).containsExactly("Mo, 14.06.  Palma 18:00", "Di, 15.06.  Marseille");
    }

    @Test
    void untereinanderBleibtUntereinander() {
        String tsv = HEAD + word(1, 1, 10, 100, 200, "Abfahrt") + word(2, 1, 10, 130, 200, "Ankunft");

        assertThat(ScanRows.of(tsv).lines()).containsExactly("Abfahrt", "Ankunft");
    }

    @Test
    void textOhneWortlisteBleibtUnveraendert() {
        assertThat(ScanRows.of("Hallo\nWelt")).isEqualTo("Hallo\nWelt");
    }
}
