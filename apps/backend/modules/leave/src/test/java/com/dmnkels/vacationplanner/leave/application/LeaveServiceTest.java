package com.dmnkels.vacationplanner.leave.application;

import com.dmnkels.vacationplanner.common.domain.Holiday;
import com.dmnkels.vacationplanner.common.domain.Holidays;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.leave.domain.LeaveBlockRecommender;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntry;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntryRepository;
import com.dmnkels.vacationplanner.leave.domain.LeaveKind;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettings;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettingsRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    private final LeaveSettingsRepository settings = mock(LeaveSettingsRepository.class);
    private final LeaveEntryRepository entries = mock(LeaveEntryRepository.class);
    private final TripFacts trips = mock(TripFacts.class);
    private final TripAccess access = mock(TripAccess.class);
    private final Holidays holidays = mock(Holidays.class);
    private final LeaveService service = new LeaveService(settings, entries, trips, access, holidays,
            Clock.fixed(TODAY.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), java.time.ZoneOffset.UTC));

    private void nichtsHinterlegt() {
        when(settings.find(any(), eq(2027))).thenReturn(Optional.empty());
        when(settings.find(any(), eq(2028))).thenReturn(Optional.empty());
        when(entries.findByUser(any(), any(), any())).thenReturn(List.of());
        when(trips.fixedTripsOf(any())).thenReturn(List.of());
        when(holidays.holidays(any(), any(), any())).thenReturn(List.of());
    }

    @Test
    void ohneEinstellungenWirdMitDemStandardGerechnetUndDaraufHingewiesen() {
        nichtsHinterlegt();

        LeaveService.YearOverview overview = service.overview(USER, 2027);

        assertThat(overview.settingsConfigured()).isFalse();
        assertThat(overview.settings().allowanceDays()).isEqualTo(30);
        assertThat(overview.settings().workingDaysAsIsoNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(overview.note()).isEqualTo(LeaveService.NOTE_NO_SETTINGS);
        assertThat(overview.holidaysAvailable()).isTrue();
        assertThat(overview.summary().plannedTotal()).isZero();
        assertThat(overview.summary().remaining()).isEqualTo(30);
    }

    @Test
    void reisenMitFestemZeitraumUndEigeneUrlaubstageZaehlenAlsVerplant() {
        LocalDate monday = LocalDate.of(2027, 3, 1);
        nichtsHinterlegt();
        when(trips.fixedTripsOf(USER)).thenReturn(List.of(
                new TripOutline(UUID.randomUUID(), "Rom", new TripFact("EUR", monday, monday.plusDays(6)), List.of()),
                new TripOutline(UUID.randomUUID(), "Lissabon", new TripFact("EUR", LocalDate.of(2027, 4, 1),
                        LocalDate.of(2027, 4, 4)), List.of())));
        when(entries.findByUser(eq(USER), any(), any())).thenReturn(List.of(
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 6, 1), LeaveKind.LEAVE, null),
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 12, 28), LeaveKind.BLOCKED, null)));

        LeaveService.YearOverview overview = service.overview(USER, 2027);

        // Rom: Mo 1.3. bis So 7.3. = 5 Arbeitstage; Lissabon: Do 1.4. bis So 4.4. = 2.
        assertThat(overview.trips()).extracting(LeaveService.PlannedBlock::leaveDays).containsExactly(5, 2);
        assertThat(overview.summary().fromTrips()).isEqualTo(7);
        assertThat(overview.summary().ownEntries()).isEqualTo(1);
        assertThat(overview.summary().plannedTotal()).isEqualTo(8);
        assertThat(overview.summary().remaining()).isEqualTo(22);
        assertThat(overview.entries()).hasSize(2);
        assertThat(overview.note()).isEqualTo(LeaveService.NOTE_NO_SETTINGS);
    }

    @Test
    void einAusfallDerFeiertageWirdErklaertUndEsBleibenDieWochenenden() {
        nichtsHinterlegt();
        when(holidays.holidays(any(), any(), any())).thenThrow(new IllegalStateException("Jollyday defekt"));

        LeaveService.Recommendation recommendation = service.recommend(USER, 2027, 5, 1);

        assertThat(recommendation.holidaysAvailable()).isFalse();
        assertThat(recommendation.note()).isEqualTo(LeaveService.NOTE_NO_HOLIDAYS);
        assertThat(recommendation.proposals()).isNotEmpty();
        LeaveBlockRecommender.Proposal best = recommendation.proposals().getFirst();
        assertThat(best.leaveDays()).isEqualTo(5);
        assertThat(best.freeDays()).isEqualTo(9);
        assertThat(best.holidays()).isEmpty();
    }

    @Test
    void eineUnbekannteRegionWirdBeimSpeichernAbgelehnt() {
        when(holidays.holidays(any(), any(), eq("xx"))).thenThrow(new IllegalArgumentException("xx"));

        assertThatThrownBy(() -> service.saveSettings(USER, 2027, 28, List.of(1, 2, 3, 4, 5), "xx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unbekannte Feiertagsregion: xx");
    }

    @Test
    void unvollstaendigeEinstellungenWerdenAbgelehnt() {
        assertThatThrownBy(() -> service.saveSettings(USER, 2027, null, List.of(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("allowanceDays");
        assertThatThrownBy(() -> service.saveSettings(USER, 2027, 28, List.of(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("workingDays");
        assertThatThrownBy(() -> service.saveSettings(USER, 2027, 28, List.of(8), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("workingDays");
        assertThatThrownBy(() -> service.saveSettings(USER, 1999, 28, List.of(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Jahr");
    }

    @Test
    void vollstaendigeEinstellungenWerdenGespeichert() {
        when(holidays.holidays(any(), any(), eq("nw"))).thenReturn(List.of());

        LeaveSettings saved = service.saveSettings(USER, 2027, 28, List.of(5, 1, 2, 3, 4), " NW ");

        assertThat(saved.allowanceDays()).isEqualTo(28);
        assertThat(saved.workingDaysAsIsoNumbers()).containsExactly(1, 2, 3, 4, 5);
        assertThat(saved.subdivision()).isEqualTo("nw");
        verify(settings).save(saved);
    }

    @Test
    void jeTagGibtEsHoechstensEinenEintrag() {
        LocalDate date = LocalDate.of(2027, 5, 7);
        when(entries.find(USER, date)).thenReturn(Optional.of(
                new LeaveEntry(UUID.randomUUID(), USER, date, LeaveKind.LEAVE, null)));

        assertThatThrownBy(() -> service.addEntry(USER, date, LeaveKind.BLOCKED, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Für diesen Tag gibt es schon einen Eintrag.");
        assertThatThrownBy(() -> service.addEntry(USER, null, LeaveKind.LEAVE, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("date");
        assertThatThrownBy(() -> service.addEntry(USER, date, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kind");
        assertThatThrownBy(() -> service.addEntry(USER, date, LeaveKind.LEAVE, "x".repeat(501)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("500");
    }

    @Test
    void eintragSpeichernLoeschenUndNichtFinden() {
        LocalDate date = LocalDate.of(2027, 5, 7);
        when(entries.find(USER, date)).thenReturn(Optional.empty());
        when(entries.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(entries.delete(any(), eq(USER))).thenReturn(false);

        LeaveEntry saved = service.addEntry(USER, date, LeaveKind.LEAVE, "Brückentag");
        assertThat(saved.id()).isNotNull();
        assertThat(saved.kind()).isEqualTo(LeaveKind.LEAVE);
        assertThat(saved.note()).isEqualTo("Brückentag");

        assertThatThrownBy(() -> service.deleteEntry(USER, saved.id()))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Eintrag nicht gefunden");
    }

    @Test
    void sperrtageUndReisenSchrumpfenDieEmpfehlung() {
        nichtsHinterlegt();
        when(trips.fixedTripsOf(USER)).thenReturn(List.of(new TripOutline(UUID.randomUUID(), "Rom",
                new TripFact("EUR", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 7)), List.of())));
        when(entries.findByUser(eq(USER), any(), any())).thenReturn(List.of(
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 3, 29), LeaveKind.BLOCKED, null)));

        LeaveService.Recommendation one = service.recommend(USER, 2027, 1, 1);

        assertThat(one.proposals()).isNotEmpty();
        for (LeaveBlockRecommender.Proposal proposal : one.proposals()) {
            for (LocalDate date = proposal.startDate(); !date.isAfter(proposal.endDate()); date = date.plusDays(1)) {
                assertThat(date.isBefore(LocalDate.of(2027, 3, 1)) || date.isAfter(LocalDate.of(2027, 3, 7)))
                        .as("Reisetag %s bleibt außen vor", date).isTrue();
                assertThat(date).isNotEqualTo(LocalDate.of(2027, 3, 29));
            }
        }
        assertThat(one.note()).isNull();
    }

    @Test
    void ohneRestkontingentGibtEsEinenHinweisStattEinerEmpfehlung() {
        nichtsHinterlegt();
        when(settings.find(USER, 2027)).thenReturn(Optional.of(
                new LeaveSettings(USER, 2027, 5, new java.util.HashSet<>(List.of(java.time.DayOfWeek.MONDAY,
                        java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.WEDNESDAY)), null)));
        when(entries.findByUser(eq(USER), any(), any())).thenReturn(List.of(
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 1, 4), LeaveKind.LEAVE, null),
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 1, 5), LeaveKind.LEAVE, null),
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 1, 6), LeaveKind.LEAVE, null),
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 1, 11), LeaveKind.LEAVE, null),
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 1, 12), LeaveKind.LEAVE, null)));

        LeaveService.Recommendation none = service.recommend(USER, 2027, null, 1);

        assertThat(none.daysRequested()).isZero();
        assertThat(none.proposals()).isEmpty();
        assertThat(none.note()).isNull();
    }

    @Test
    void imLaufendenJahrBeginntDieEmpfehlungHeute() {
        nichtsHinterlegt();

        LeaveService.Recommendation thisYear = service.recommend(USER, 2026, 1, 1);

        assertThat(thisYear.year()).isEqualTo(2026);
        assertThat(thisYear.proposals()).isNotEmpty();
        assertThat(thisYear.proposals()).allSatisfy(p -> assertThat(p.startDate()).isAfterOrEqualTo(TODAY));
        assertThat(thisYear.note()).isNull();
    }

    @Test
    void ungueltigeWuenscheWerdenAbgelehnt() {
        assertThatThrownBy(() -> service.recommend(USER, 2027, -1, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("negativ");
        assertThatThrownBy(() -> service.recommend(USER, 2027, 5, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Blöcke");
        assertThatThrownBy(() -> service.recommend(USER, 2027, 5, LeaveBlockRecommender.MAX_BLOCKS + 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Blöcke");
        assertThatThrownBy(() -> service.overview(USER, 2101))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Jahr");
        assertThatThrownBy(() -> service.entries(USER, 1999))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Jahr");
    }

    @Test
    void urlaubstageEinerReiseJeZeitraum() {
        UUID tripId = UUID.randomUUID();
        when(settings.find(any(), eq(2027))).thenReturn(Optional.empty());
        when(holidays.holidays(any(), any(), any())).thenReturn(List.of());
        when(trips.outlineOf(tripId)).thenReturn(Optional.of(new TripOutline(tripId, "Rom",
                new TripFact("EUR", LocalDate.of(2027, 6, 12), LocalDate.of(2027, 6, 18)), List.of(
                        new TripOutline.PeriodOptionFact(UUID.randomUUID(), LocalDate.of(2027, 6, 12),
                                LocalDate.of(2027, 6, 18), true),
                        new TripOutline.PeriodOptionFact(UUID.randomUUID(), LocalDate.of(2027, 6, 12),
                                LocalDate.of(2027, 6, 14), false)))));

        LeaveService.TripLeaveCost cost = service.tripLeaveCost(USER, tripId);

        verify(access).requireView(tripId, USER);
        assertThat(cost.title()).isEqualTo("Rom");
        assertThat(cost.periods()).hasSize(2);
        assertThat(cost.periods().get(0).leaveDays()).isEqualTo(5); // Sa–Fr: Montag bis Freitag
        assertThat(cost.periods().get(0).preferred()).isTrue();
        assertThat(cost.periods().get(0).cheapest()).isFalse();
        assertThat(cost.periods().get(1).leaveDays()).isEqualTo(1); // Sa–Mo
        assertThat(cost.periods().get(1).cheapest()).isTrue();
        assertThat(cost.fixedLeaveDays()).isEqualTo(5);
        assertThat(cost.workingDays()).containsExactly(1, 2, 3, 4, 5);
        assertThat(cost.subdivision()).isNull();
    }

    @Test
    void eineReiseOhneFestenZeitraumHatKeineFixenUrlaubstage() {
        UUID tripId = UUID.randomUUID();
        when(settings.find(any(), anyInt())).thenReturn(Optional.empty());
        when(holidays.holidays(any(), any(), any())).thenReturn(List.of());
        when(trips.outlineOf(tripId)).thenReturn(Optional.of(new TripOutline(tripId, "Idee",
                new TripFact("EUR", null, null), List.of())));

        LeaveService.TripLeaveCost cost = service.tripLeaveCost(USER, tripId);

        assertThat(cost.fixedLeaveDays()).isNull();
        assertThat(cost.periods()).isEmpty();
    }

    @Test
    void eineFremdeOderFehlendeReiseGibtEsNicht() {
        UUID tripId = UUID.randomUUID();
        when(trips.outlineOf(tripId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.tripLeaveCost(USER, tripId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Trip nicht gefunden: " + tripId);
    }

    @Test
    void dieEmpfehlungNutztDasRestkontingentAlsVorgabe() {
        nichtsHinterlegt();
        when(settings.find(USER, 2027)).thenReturn(Optional.of(
                new LeaveSettings(USER, 2027, 12, new java.util.HashSet<>(List.of(java.time.DayOfWeek.MONDAY,
                        java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.THURSDAY,
                        java.time.DayOfWeek.FRIDAY)), "nw")));
        when(entries.findByUser(eq(USER), any(), any())).thenReturn(List.of(
                new LeaveEntry(UUID.randomUUID(), USER, LocalDate.of(2027, 2, 1), LeaveKind.LEAVE, null)));

        LeaveService.Recommendation rest = service.recommend(USER, 2027, null, 1);

        assertThat(rest.daysRequested()).isEqualTo(11);
        assertThat(rest.proposals()).allMatch(p -> p.leaveDays() <= 11);
    }
}
