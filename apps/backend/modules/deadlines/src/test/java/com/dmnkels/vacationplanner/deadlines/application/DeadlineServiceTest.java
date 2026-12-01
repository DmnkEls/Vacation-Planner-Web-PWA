package com.dmnkels.vacationplanner.deadlines.application;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.error.ForbiddenOperationException;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import com.dmnkels.vacationplanner.deadlines.domain.Deadline;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineNotFoundException;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview.TripDeadlinesGroup;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStateRepository;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStatus;
import com.dmnkels.vacationplanner.deadlines.domain.Deadlines;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeadlineServiceTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID ANDERE_REISE = UUID.randomUUID();
    private static final UUID GELÖSCHTE_REISE = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);

    private final TripAccess access = mock(TripAccess.class, CALLS_REAL_METHODS);
    private final TripFacts trips = mock(TripFacts.class);
    private final InMemoryState state = new InMemoryState();
    private final Clock clock = Clock.fixed(Instant.parse("2027-03-01T10:00:00Z"), ZoneId.of("Europe/Berlin"));

    private final UUID bezahlteZahlung = UUID.randomUUID();
    private final UUID offeneZahlung = UUID.randomUUID();
    private final UUID storno = UUID.randomUUID();
    private final UUID checkIn = UUID.randomUUID();

    /** Budget: eine bezahlte (Fachmodul führt den Bezahltag) und eine offene Zahlung. */
    private final TripDeadlines budget = tripId -> tripId.equals(TRIP) ? List.of(
            new TripDeadlines.TripDeadline(TODAY.minusDays(2), "BUDGET_PAYMENT", bezahlteZahlung, "Hotel",
                    new BigDecimal("300.00"), TODAY.minusDays(3)),
            new TripDeadlines.TripDeadline(TODAY.plusDays(10), "BUDGET_PAYMENT", offeneZahlung, "Hotel",
                    new BigDecimal("1200.00"), null)) : List.of();

    /** Unterkünfte: Stornofrist (schon vorbei, nicht angehakt) und Check-in (angehakt). */
    private final TripDeadlines unterkuenfte = tripId -> tripId.equals(TRIP) ? List.of(
            new TripDeadlines.TripDeadline(TODAY.plusDays(20), "ACCOMMODATION_CHECKIN", checkIn, "Hotel Colombo",
                    null, null),
            new TripDeadlines.TripDeadline(TODAY.minusDays(3), "ACCOMMODATION_CANCELLATION", storno, "Hotel Colombo",
                    new BigDecimal("1200.00"), null)) : List.of();

    private DeadlineService service;

    @BeforeEach
    void setUp() {
        when(access.roleOf(TRIP, USER)).thenReturn(Optional.of(TripRole.OWNER));
        when(access.tripIdsOf(USER)).thenReturn(new HashSet<>(Set.of(TRIP, ANDERE_REISE, GELÖSCHTE_REISE)));
        when(trips.factOf(TRIP)).thenReturn(Optional.of(new com.dmnkels.vacationplanner.common.domain.TripFact("EUR", TODAY, TODAY.plusDays(30))));
        state.saveDone(TRIP, new DeadlineRef("ACCOMMODATION_CHECKIN", checkIn), TODAY.minusDays(1), USER);
        service = new DeadlineService(List.of(budget, unterkuenfte), state, access, trips, clock);
    }

    @Test
    void listetFristenAllerQuellenNachDatumSortiertMitStand() {
        Deadlines result = service.list(TRIP, USER);

        assertThat(result.today()).isEqualTo(TODAY);
        assertThat(result.reminderDays()).containsExactly(7, 2);
        assertThat(result.deadlines()).extracting(Deadline::dueOn, Deadline::kind, Deadline::status, Deadline::doneOn,
                        Deadline::doneBySource)
                .containsExactly(
                        tuple(TODAY.minusDays(3), "ACCOMMODATION_CANCELLATION", DeadlineStatus.MISSED, null, false),
                        tuple(TODAY.minusDays(2), "BUDGET_PAYMENT", DeadlineStatus.DONE, TODAY.minusDays(3), true),
                        tuple(TODAY.plusDays(10), "BUDGET_PAYMENT", DeadlineStatus.OPEN, null, false),
                        tuple(TODAY.plusDays(20), "ACCOMMODATION_CHECKIN", DeadlineStatus.DONE, TODAY.minusDays(1), false));
        assertThat(result.deadlines().get(1).amountInTripCurrency()).isEqualByComparingTo("300.00");
    }

    @Test
    void hakenSetzenUndNehmenAendertDenStand() {
        DeadlineRef ref = new DeadlineRef("BUDGET_PAYMENT", offeneZahlung);

        Deadlines done = service.setDone(TRIP, ref, true, USER);
        Deadlines undone = service.setDone(TRIP, ref, false, USER);

        assertThat(done.deadlines()).filteredOn(d -> d.referenceId().equals(offeneZahlung)).singleElement()
                .satisfies(d -> {
                    assertThat(d.status()).isEqualTo(DeadlineStatus.DONE);
                    assertThat(d.doneOn()).isEqualTo(TODAY);
                    assertThat(d.doneBySource()).isFalse();
                });
        assertThat(undone.deadlines()).filteredOn(d -> d.referenceId().equals(offeneZahlung)).singleElement()
                .extracting(Deadline::status).isEqualTo(DeadlineStatus.OPEN);
        assertThat(state.doneBy).isNull();
    }

    @Test
    void hakenDerFachmoduleFuehrenSichSelbst() {
        assertThatThrownBy(() -> service.setDone(TRIP, new DeadlineRef("BUDGET_PAYMENT", bezahlteZahlung), false, USER))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fachmodul");
        assertThatThrownBy(() -> service.setDone(TRIP, new DeadlineRef("BUDGET_PAYMENT", UUID.randomUUID()), true, USER))
                .isInstanceOf(DeadlineNotFoundException.class);
    }

    @Test
    void rechteGeltenAuchHier() {
        when(access.roleOf(TRIP, USER)).thenReturn(Optional.of(TripRole.VIEWER));

        assertThat(service.list(TRIP, USER).deadlines()).hasSize(4);
        assertThatThrownBy(() -> service.setDone(TRIP, new DeadlineRef("BUDGET_PAYMENT", offeneZahlung), true, USER))
                .isInstanceOf(ForbiddenOperationException.class);
        assertThatThrownBy(() -> service.updateSettings(TRIP, ReminderSettings.DEFAULT, USER))
                .isInstanceOf(ForbiddenOperationException.class);

        when(access.roleOf(TRIP, USER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.list(TRIP, USER)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void einstellungenJeReiseErsetzenDenStandard() {
        Deadlines changed = service.updateSettings(TRIP, new ReminderSettings(List.of(3, 14)), USER);

        assertThat(changed.reminderDays()).containsExactly(14, 3);
        assertThat(service.list(TRIP, USER).reminderDays()).containsExactly(14, 3);
    }

    @Test
    void uebersichtUeberAlleReisenDesNutzersLaesstFremdeWeg() {
        // die andere Reise hat eine eigene Quelle; die dritte Reise existiert nicht mehr (factOf leer)
        UUID andereZahlung = UUID.randomUUID();
        TripDeadlines andereQuelle = tripId -> tripId.equals(ANDERE_REISE) || tripId.equals(GELÖSCHTE_REISE)
                ? List.of(new TripDeadlines.TripDeadline(TODAY, "BUDGET_PAYMENT", andereZahlung, "Mietwagen", null, null))
                : List.of();
        when(trips.factOf(ANDERE_REISE)).thenReturn(
                Optional.of(new com.dmnkels.vacationplanner.common.domain.TripFact("EUR", TODAY, TODAY.plusDays(3))));
        DeadlineService mitDreiQuellen = new DeadlineService(List.of(budget, unterkuenfte, andereQuelle), state,
                access, trips, clock);

        DeadlineOverview all = mitDreiQuellen.listAll(USER);

        assertThat(all.today()).isEqualTo(TODAY);
        assertThat(all.trips()).extracting(TripDeadlinesGroup::tripId, TripDeadlinesGroup::editable)
                .containsExactly(tuple(TRIP, true), tuple(ANDERE_REISE, false)); // andere Reise: ohne Rolle = nur lesen
        assertThat(all.trips().get(0).deadlines()).extracting(Deadline::dueOn)
                .containsExactly(TODAY.minusDays(3), TODAY.minusDays(2), TODAY.plusDays(10), TODAY.plusDays(20));
        assertThat(all.trips().get(1).deadlines()).extracting(Deadline::dueOn).containsExactly(TODAY);
    }

    /** In-Memory-Umsetzung des State-Ports für den Service-Test. */
    static class InMemoryState implements DeadlineStateRepository {
        final Map<UUID, Map<DeadlineRef, LocalDate>> marks = new HashMap<>();
        final Map<UUID, ReminderSettings> settings = new HashMap<>();
        final Set<String> sent = new HashSet<>();
        UUID doneBy;

        @Override
        public Map<DeadlineRef, LocalDate> doneMarksOf(UUID tripId) {
            return marks.getOrDefault(tripId, Map.of());
        }

        @Override
        public void saveDone(UUID tripId, DeadlineRef ref, LocalDate doneOn, UUID userId) {
            marks.computeIfAbsent(tripId, k -> new HashMap<>()).put(ref, doneOn);
            doneBy = userId;
        }

        @Override
        public void deleteDone(UUID tripId, DeadlineRef ref) {
            marks.computeIfAbsent(tripId, k -> new HashMap<>()).remove(ref);
            doneBy = null;
        }

        @Override
        public Optional<ReminderSettings> settingsOf(UUID tripId) {
            return Optional.ofNullable(settings.get(tripId));
        }

        @Override
        public void saveSettings(UUID tripId, ReminderSettings s) {
            settings.put(tripId, s);
        }

        @Override
        public boolean reminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore) {
            return sent.contains(key(tripId, ref, dueOn, daysBefore));
        }

        @Override
        public void markReminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore) {
            sent.add(key(tripId, ref, dueOn, daysBefore));
        }

        @Override
        public void deleteByTrip(UUID tripId) {
            marks.remove(tripId);
            settings.remove(tripId);
        }

        private static String key(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore) {
            return tripId + "|" + ref.kind() + "|" + ref.referenceId() + "|" + dueOn + "|" + daysBefore;
        }
    }
}
