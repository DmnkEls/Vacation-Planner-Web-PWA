package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TicketRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2031, 1, 1);

    @Test
    void tourzeileMitDatumUndUhrzeitWirdEinTicket() {
        List<BookingDraft.Ticket> tickets = TicketRules.of(
                "Deine Buchung\nGetYourGuide: Altstadt-Tour am 12.04.2031 um 10:00 Uhr\nHotel Nord, 3 Nächte", TODAY);

        assertThat(tickets).containsExactly(new BookingDraft.Ticket("GetYourGuide: Altstadt-Tour", null,
                LocalDate.of(2031, 4, 12), LocalTime.of(10, 0)));
    }

    @Test
    void ticketOhneUhrzeitBleibtOhneUhrzeit() {
        List<BookingDraft.Ticket> tickets = TicketRules.of("Eintritt Museum – 14.05.2031", TODAY);

        assertThat(tickets).singleElement().satisfies(t -> {
            assertThat(t.title()).isEqualTo("Eintritt Museum");
            assertThat(t.date()).isEqualTo(LocalDate.of(2031, 5, 14));
            assertThat(t.time()).isNull();
        });
    }

    @Test
    void zeileMitZweiDatenUndOhneTicketwortWirdUebergangen() {
        assertThat(TicketRules.of("Tour 12.04.2031 bis 14.04.2031", TODAY)).isEmpty();
        assertThat(TicketRules.of("Flug LH 400 am 12.04.2031 10:00", TODAY)).isEmpty();
        assertThat(TicketRules.of(null, TODAY)).isEmpty();
    }

    @Test
    void doppelteZeilenZaehlenNurEinmalUndHoechstensSechs() {
        StringBuilder text = new StringBuilder("Tour Eins 12.04.2031\nTour Eins 12.04.2031\n");
        for (int i = 2; i <= 9; i++) {
            text.append("Tour Nummer ").append(i).append(" 1").append(i % 3 + 2).append(".04.2031\n");
        }
        List<BookingDraft.Ticket> tickets = TicketRules.of(text.toString(), TODAY);

        assertThat(tickets).hasSize(TicketRules.MAX_TICKETS);
        assertThat(tickets.stream().filter(t -> t.title().equals("Tour Eins")).count()).isEqualTo(1);
    }

    @Test
    void titelOhneDatumUndUhrzeitUndVerbindungswoerter() {
        assertThat(TicketRules.titleOf("Führung im Dom, am 12.04.2031 um 9:30 Uhr")).contains("Führung im Dom");
        assertThat(TicketRules.titleOf("12.04.2031")).isEmpty();
    }
}
