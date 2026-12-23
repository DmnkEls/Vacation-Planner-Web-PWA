package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.integrations.bookings.BookingImportService.ConfirmPart;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    void korrigiertNurDieGenanntenZeiten() {
        BookingDraft draft = draftWithFlight();

        BookingDraft fixed = BookingImportService.applyCorrections(draft, List.of(new ConfirmPart("FLIGHT", 0,
                LocalDate.of(2026, 12, 27), LocalTime.of(11, 30), LocalDate.of(2026, 12, 27), LocalTime.of(15, 55))));

        assertThat(fixed.flights().get(0).arrivalTime()).isEqualTo(LocalTime.of(15, 55));
        assertThat(fixed.flights().get(0).number()).isEqualTo("LH 1173");
        assertThat(fixed.flights().get(0).from()).isEqualTo("LIS");
    }

    @Test
    void lehntEintraegeAbDieNichtExistieren() {
        BookingDraft draft = draftWithFlight();

        assertThatThrownBy(() -> BookingImportService.applyCorrections(draft, List.of(new ConfirmPart("FLIGHT", 3,
                LocalDate.of(2026, 12, 27), LocalTime.of(11, 30), null, LocalTime.of(14, 55)))))
                .isInstanceOf(IllegalArgumentException.class);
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

    private static BookingDraft draftWithFlight() {
        return new BookingDraft(List.of(new BookingDraft.Flight("LH 1173", "LIS", "FRA",
                LocalDate.of(2026, 12, 27), LocalTime.of(11, 30), null, LocalTime.of(14, 55))), null, null, null, null);
    }
}
