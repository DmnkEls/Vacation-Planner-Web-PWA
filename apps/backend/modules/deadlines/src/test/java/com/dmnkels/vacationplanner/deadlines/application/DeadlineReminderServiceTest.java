package com.dmnkels.vacationplanner.deadlines.application;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import com.dmnkels.vacationplanner.deadlines.domain.event.DeadlineReminderDue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeadlineReminderServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);
    private final TripFacts trips = mock(TripFacts.class);
    private final List<Object> published = new ArrayList<>();
    private final EventBus events = published::add;
    private final DeadlineServiceTest.InMemoryState state = new DeadlineServiceTest.InMemoryState();
    private final Clock clock = Clock.fixed(Instant.parse("2027-03-01T05:00:00Z"), ZoneId.of("Europe/Berlin"));

    private final UUID reise = UUID.randomUUID();
    private final UUID vergangeneReise = UUID.randomUUID();
    private final UUID fälligIn7 = UUID.randomUUID();
    private final UUID bezahlt = UUID.randomUUID();
    private final UUID schonErinnert = UUID.randomUUID();
    private final UUID fälligIn3 = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TripDeadlines quellen = tripId -> {
            if (tripId.equals(vergangeneReise)) {
                return List.of(new TripDeadlines.TripDeadline(TODAY.plusDays(7), "BUDGET_PAYMENT", UUID.randomUUID(),
                        "Alte Reise", null, null));
            }
            return List.of(
                    new TripDeadlines.TripDeadline(TODAY.plusDays(7), "BUDGET_PAYMENT", fälligIn7, "Hotel",
                            new BigDecimal("1200.00"), null),
                    new TripDeadlines.TripDeadline(TODAY.plusDays(7), "BUDGET_PAYMENT", bezahlt, "Flug", null, TODAY),
                    new TripDeadlines.TripDeadline(TODAY.plusDays(7), "ACCOMMODATION_CHECKIN", schonErinnert, "Hotel", null, null),
                    new TripDeadlines.TripDeadline(TODAY.plusDays(3), "BUDGET_PAYMENT", fälligIn3, "Mietwagen", null, null),
                    new TripDeadlines.TripDeadline(TODAY.plusDays(5), "ROUTE_BOARDING", UUID.randomUUID(), "Flug HAM → FCO", null, null));
        };
        when(trips.allTripIds()).thenReturn(List.of(reise, vergangeneReise));
        when(trips.factOf(reise)).thenReturn(Optional.of(new TripFact("EUR", TODAY, TODAY.plusDays(20))));
        when(trips.factOf(vergangeneReise)).thenReturn(Optional.of(new TripFact("EUR", TODAY.minusDays(30), TODAY.minusDays(7))));
        state.saveSettings(reise, new ReminderSettings(List.of(3, 7)));
        state.markReminderSent(reise, new DeadlineRef("ACCOMMODATION_CHECKIN", schonErinnert), TODAY.plusDays(7), 7);
        DeadlineService deadlines = new DeadlineService(List.of(quellen), state, mock(TripAccess.class), trips, clock);
        service = new DeadlineReminderService(deadlines, trips, state, events, clock);
    }

    private DeadlineReminderService service;

    @Test
    void erinnertGenauEinmalProFristAbstandUndUeberspringtErledigteUndVergangeneReisen() {
        int sent = service.sendDue(TODAY);

        assertThat(sent).isEqualTo(2);
        assertThat(published).hasSize(2).allSatisfy(e -> {
            DeadlineReminderDue event = (DeadlineReminderDue) e;
            assertThat(event.tripId()).isEqualTo(reise);
            assertThat(event.currency()).isEqualTo("EUR");
            assertThat(event.occurredAt()).isEqualTo(Instant.parse("2027-03-01T05:00:00Z"));
        });
        // in der Reihenfolge der Liste: erst die fälligere Mietwagen-Zahlung (3 Tage), dann das Hotel (7 Tage)
        DeadlineReminderDue erste = (DeadlineReminderDue) published.get(0);
        assertThat(erste.referenceId()).isEqualTo(fälligIn3);
        assertThat(erste.daysBefore()).isEqualTo(3);
        DeadlineReminderDue zweite = (DeadlineReminderDue) published.get(1);
        assertThat(zweite.referenceId()).isEqualTo(fälligIn7);
        assertThat(zweite.daysBefore()).isEqualTo(7);
        assertThat(zweite.amountInTripCurrency()).isEqualByComparingTo("1200.00");
        assertThat(zweite.title()).isEqualTo("Hotel");

        // zweiter Lauf am selben Tag: nichts mehr
        assertThat(service.sendDue(TODAY)).isZero();
        assertThat(published).hasSize(2);
    }

    @Test
    void geloeschteReisenWerdenUebersprungen() {
        when(trips.factOf(reise)).thenReturn(Optional.empty());

        assertThat(service.sendDue(TODAY)).isZero();
    }
}
