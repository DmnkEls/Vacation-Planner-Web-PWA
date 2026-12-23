package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Der Hinweis „gelesen: …“ zeigt die Zeiten so, wie sie im Text standen – ohne sie zu korrigieren. */
class BookingImportServiceReadTimesTest {

    @Test
    void zeigtAbflugUndAnkunftWieGelesen() {
        String text = BookingImportService.readTimes(
                LocalDate.of(2026, 12, 27), LocalTime.of(11, 30), LocalDate.of(2026, 12, 27), LocalTime.of(14, 55));

        assertThat(text).isEqualTo("Abflug 27.12. 11:30, Ankunft 27.12. 14:55");
    }

    @Test
    void markiertFehlendesDatumStattEsZuErfinden() {
        String text = BookingImportService.readTimes(
                LocalDate.of(2026, 12, 27), LocalTime.of(11, 30), null, LocalTime.of(14, 55));

        assertThat(text).isEqualTo("Abflug 27.12. 11:30, Ankunft (ohne Datum) 14:55");
    }

    @Test
    void sagtWennDerFolgetagAngenommenWurde() {
        LocalDate departure = LocalDate.of(2026, 12, 27);
        OffsetDateTime nextDay = OffsetDateTime.parse("2026-12-28T06:10:00+01:00");

        assertThat(BookingImportService.nextDayHint(null, departure, nextDay)).contains("Ankunft am Folgetag angenommen");
    }

    @Test
    void keinHinweisWennDasDatumImTextStandOderDieAnkunftAmSelbenTagIst() {
        LocalDate departure = LocalDate.of(2026, 12, 27);
        OffsetDateTime sameDay = OffsetDateTime.parse("2026-12-27T14:55:00+01:00");
        OffsetDateTime nextDay = OffsetDateTime.parse("2026-12-28T06:10:00+01:00");

        assertThat(BookingImportService.nextDayHint(null, departure, sameDay)).isEmpty();
        assertThat(BookingImportService.nextDayHint(LocalDate.of(2026, 12, 28), departure, nextDay)).isEmpty();
    }
}
