package com.dmnkels.vacationplanner.integrations.restaurants;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** opening_hours-Auswertung: die übliche Syntax stimmt, alles andere gilt als nicht auswertbar statt falsch. */
class OpeningHoursTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23); // Montag
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);
    private static final LocalDate SATURDAY = MONDAY.plusDays(5);
    private static final LocalDate SUNDAY = MONDAY.plusDays(6);

    @Test
    void typischeWochenregelnMitZweiFenstern() {
        OpeningHours hours = OpeningHours.parse("Mo-Fr 12:00-15:00, 18:30-21:30; Sa 12:00-16:00");
        assertThat(hours).isNotNull();
        assertThat(hours.isOpenAt(MONDAY, 12 * 60 + 30)).isTrue();
        assertThat(hours.isOpenAt(MONDAY, 16 * 60)).isFalse();
        assertThat(hours.isOpenAt(MONDAY, 19 * 60)).isTrue();
        assertThat(hours.isOpenAt(MONDAY, 21 * 60 + 30)).isFalse();
        assertThat(hours.isOpenAt(SATURDAY, 13 * 60)).isTrue();
        assertThat(hours.isOpenAt(SATURDAY, 19 * 60)).isFalse();
        assertThat(hours.isOpenAt(SUNDAY, 13 * 60)).isFalse();
    }

    @Test
    void fensterUeberMitternachtZaehltAufDenNaechstenTag() {
        OpeningHours hours = OpeningHours.parse("Mo-Su 11:30-02:00");
        assertThat(hours.isOpenAt(TUESDAY, 60)).as("Dienstag 01:00 – noch Montags Fenster").isTrue();
        assertThat(hours.isOpenAt(TUESDAY, 3 * 60)).isFalse();
        assertThat(hours.isOpenAt(TUESDAY, 23 * 60)).isTrue();
        assertThat(hours.isOpenAt(TUESDAY, 11 * 60)).isFalse();
    }

    @Test
    void bisMitternachtIstKeinUeberhang() {
        OpeningHours hours = OpeningHours.parse("Mo-Su 09:00-24:00");
        assertThat(hours.isOpenAt(MONDAY, 23 * 60 + 59)).isTrue();
        assertThat(hours.isOpenAt(TUESDAY, 30)).isFalse();
        assertThat(hours.isOpenAt(MONDAY, 8 * 60 + 59)).isFalse();
    }

    @Test
    void immerGeoeffnet() {
        OpeningHours hours = OpeningHours.parse("24/7");
        assertThat(hours.isOpenAt(SUNDAY, 3 * 60)).isTrue();
    }

    @Test
    void geschlossenUeberdecktDieAnderenRegelnDesTages() {
        OpeningHours hours = OpeningHours.parse("Mo-Su 10:00-22:00; Su off");
        assertThat(hours.isOpenAt(SUNDAY, 11 * 60)).isFalse();
        assertThat(hours.isOpenAt(MONDAY, 11 * 60)).isTrue();
    }

    @Test
    void feiertageWerdenAusTageslistenHerausgerechnet() {
        // „Su,PH off“: sonntags zu; ob heute ein Feiertag ist, wissen wir nicht – der Wochentag entscheidet
        OpeningHours hours = OpeningHours.parse("Mo-Sa 10:00-20:00; Su,PH off");
        assertThat(hours.isOpenAt(SUNDAY, 11 * 60)).isFalse();
        assertThat(hours.isOpenAt(MONDAY, 11 * 60)).isTrue();

        OpeningHours withHolidays = OpeningHours.parse("Su,PH 10:00-18:00");
        assertThat(withHolidays.isOpenAt(SUNDAY, 11 * 60)).isTrue();
        assertThat(withHolidays.isOpenAt(MONDAY, 11 * 60)).isFalse();

        OpeningHours holidayOnly = OpeningHours.parse("PH off");
        assertThat(holidayOnly.isOpenAt(MONDAY, 11 * 60)).isFalse();
    }

    @Test
    void bereicheUeberDasWochenendeHinweg() {
        // „Do–Mo“ und „Do–Di“: früher ohne Tage gelesen, das Lokal galt immer als geschlossen
        OpeningHours longWeekend = OpeningHours.parse("Th-Mo 12:00-22:00");
        assertThat(longWeekend.isOpenAt(MONDAY, 13 * 60)).isTrue();
        assertThat(longWeekend.isOpenAt(SUNDAY, 13 * 60)).isTrue();
        assertThat(longWeekend.isOpenAt(TUESDAY, 13 * 60)).isFalse();

        OpeningHours closedWednesday = OpeningHours.parse("Th-Tu 10:00-16:30; We off");
        assertThat(closedWednesday.isOpenAt(TUESDAY, 11 * 60)).isTrue();
        assertThat(closedWednesday.isOpenAt(TUESDAY.plusDays(1), 11 * 60)).isFalse();
    }

    @Test
    void kommaNachDerUhrzeitBeginntEineWeitereRegel() {
        OpeningHours hours = OpeningHours.parse("Mo-Th 10:00-24:00, Fr, Sa 10:00-02:00, Su,PH 12:00-15:00, 18:00-23:00");
        assertThat(hours).isNotNull();
        assertThat(hours.isOpenAt(MONDAY, 23 * 60)).isTrue();
        assertThat(hours.isOpenAt(TUESDAY, 60)).isFalse();
        assertThat(hours.isOpenAt(SUNDAY, 60)).as("Sonntag 01:00 – noch das Fenster vom Samstag").isTrue();
        assertThat(hours.isOpenAt(SUNDAY, 16 * 60)).isFalse();
        assertThat(hours.isOpenAt(SUNDAY, 19 * 60)).isTrue();
    }

    @Test
    void deutscheKurzformHinweiseUndOffenesEnde() {
        assertThat(OpeningHours.parse("So 10:00-18:00").isOpenAt(SUNDAY, 11 * 60)).isTrue();
        assertThat(OpeningHours.parse("Mo-Fr 08:00-18:00 \"und nach Vereinbarung\"").isOpenAt(MONDAY, 9 * 60)).isTrue();
        OpeningHours openEnd = OpeningHours.parse("Mo-Fr 17:00+");
        assertThat(openEnd.isOpenAt(MONDAY, 18 * 60)).isTrue();
        assertThat(openEnd.isOpenAt(MONDAY, 16 * 60)).isFalse();
        assertThat(openEnd.isOpenAt(TUESDAY, 60)).isFalse();
    }

    @Test
    void nichtAuswertbareAngabenLiefernNull() {
        assertThat(OpeningHours.parse(null)).isNull();
        assertThat(OpeningHours.parse("   ")).isNull();
        assertThat(OpeningHours.parse("sunrise-sunset")).isNull();
        assertThat(OpeningHours.parse("Mar-Oct Mo-Fr 10:00-18:00")).isNull();
        assertThat(OpeningHours.parse("Mo-Fr 10:00-25:00")).isNull();
        assertThat(OpeningHours.parse("Mo-Fr")).isNull();
        assertThat(OpeningHours.parse("Mo 10:00-14:00; Tu sunrise+")).isNull();
    }
}
