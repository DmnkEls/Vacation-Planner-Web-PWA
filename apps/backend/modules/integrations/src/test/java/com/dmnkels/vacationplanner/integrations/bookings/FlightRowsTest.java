package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Flugzeilen in den üblichen Satzbildern; alles andere bleibt dem Sprachmodell. */
class FlightRowsTest {

    private static List<BookingDraft.Flight> rows(String text) {
        return FlightRows.of(text, BookingFactsTest.TODAY, Set.of("HAM", "MAD", "FNC", "DUS", "PMI", "MUC", "BKK", "LAX", "AKL")::contains);
    }

    private static BookingDraft.Flight flight(String number, String from, String to, String day, String departure, String arrives, String arrival) {
        return new BookingDraft.Flight(number, from, to, LocalDate.parse(day), LocalTime.parse(departure), arrives == null ? null : LocalDate.parse(arrives),
                LocalTime.parse(arrival));
    }

    @Test
    void veranstalterMitZeitDavorUndNummerDanach() {
        assertThat(rows("""
                12.06.2027 – 13.06.2027 Hinflug bestätigt
                Voraussichtliche Flugzeit: 21:25 – 01:10 Uhr (3h 45m)
                Hamburg (HAM) > Madrid (MAD)
                Musterair HB4410 – Economy
                Voraussichtliche Flugzeit: 07:05 – 08:40 Uhr (2h 35m)
                Madrid (MAD) > Funchal (FNC)
                Musterair HB72 – Economy
                """)).containsExactly(
                flight("HB 4410", "HAM", "MAD", "2027-06-12", "21:25", null, "01:10"),
                flight("HB 72", "MAD", "FNC", "2027-06-13", "07:05", null, "08:40"));
    }

    @Test
    void allesInEinerZeile() {
        assertThat(rows("HB 4410  03.06.2027  Düsseldorf (DUS) 06:15 – Palma (PMI) 08:35\nHB 4411  10.06.2027  Palma (PMI) 20:10 – Düsseldorf (DUS) 22:40"))
                .extracting(BookingDraft.Flight::number, BookingDraft.Flight::from, BookingDraft.Flight::departureDate)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("HB 4410", "DUS", LocalDate.of(2027, 6, 3)),
                        org.assertj.core.groups.Tuple.tuple("HB 4411", "PMI", LocalDate.of(2027, 6, 10)));
    }

    @Test
    void abflugUndAnkunftUntereinander() {
        assertThat(rows("Flug HB 772\nAbflug München MUC 21 Nov 2027 21:55\nAnkunft Bangkok BKK 22 Nov 2027 14:20"))
                .containsExactly(flight("HB 772", "MUC", "BKK", "2027-11-21", "21:55", "2027-11-22", "14:20"));
    }

    @Test
    void ankunftZweiTageSpaeterBleibt() {
        assertThat(rows("HB 90 am 01.11.2027: LAX 22:30 – AKL 08:15 +2")).containsExactly(flight("HB 90", "LAX", "AKL", "2027-11-01", "22:30", "2027-11-03", "08:15"));
    }

    @Test
    void ortsnamenOhneCodeNurMitFlugnummer() {
        assertThat(rows("HB 712 Düsseldorf - Fuerteventura 17.10.2027 05:40 10:05")).extracting(BookingDraft.Flight::to).containsExactly("FUE");
        assertThat(rows("Zug Düsseldorf - Frankfurt 17.10.2027 05:40 07:05")).isEmpty();
    }

    @Test
    void ohneTagOderZeitKeinFlug() {
        assertThat(rows("HB 4410 Düsseldorf (DUS) – Palma (PMI) 06:15 – 08:35")).isEmpty();
        assertThat(rows("HB 4410 am 03.06.2027 Düsseldorf (DUS) – Palma (PMI)")).isEmpty();
        assertThat(rows("Danke für deine Buchung.")).isEmpty();
    }
}
