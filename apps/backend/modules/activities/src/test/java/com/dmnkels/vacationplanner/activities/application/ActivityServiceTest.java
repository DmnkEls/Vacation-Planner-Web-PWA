package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.Activity;
import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.ActivityRepository;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityServiceTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID OTHER_TRIP = UUID.randomUUID();
    private static final LocalDate START = LocalDate.of(2027, 3, 5);
    private static final LocalDate END = LocalDate.of(2027, 3, 9);

    private final Map<UUID, Activity> store = new LinkedHashMap<>();
    private final ActivityRepository repo = new ActivityRepository() {
        @Override
        public Activity save(Activity a) {
            store.put(a.id(), a);
            return a;
        }

        @Override
        public Optional<Activity> findById(UUID id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public List<Activity> findByTripId(UUID tripId) {
            return store.values().stream().filter(a -> a.tripId().equals(tripId))
                    .sorted(Comparator.comparing(Activity::date)
                            .thenComparing(a -> a.startTime() == null ? LocalTime.MAX : a.startTime())
                            .thenComparingInt(Activity::position))
                    .toList();
        }

        @Override
        public long countByTripId(UUID tripId) {
            return findByTripId(tripId).size();
        }

        @Override
        public void deleteById(UUID id) {
            store.remove(id);
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            store.values().removeIf(a -> a.tripId().equals(tripId));
        }
    };
    private TripFacts facts = facts(Optional.of(new TripFact("EUR", START, END)));
    private final ActivityService service = new ActivityService(repo, facts);

    private static ActivityInput input(LocalDate date, LocalTime time, String title, String amount, String currency,
                                      String rate, BookingStatus status) {
        return new ActivityInput(date, time, title, null, null, null, null,
                amount == null ? null : new BigDecimal(amount), currency,
                rate == null ? null : new BigDecimal(rate), status, null, null);
    }

    private Activity add(String title, LocalDate date, LocalTime time) {
        return service.add(TRIP, input(date, time, title, null, null, null, null));
    }

    @Test
    void anlegenHängtAnsEndeDesTages() {
        Activity idea = add("Altstadt bummeln", START, null);
        Activity tour = add("Fjordkurs", START, LocalTime.of(10, 0));
        Activity next = add("Bergbahn", START.plusDays(1), null);
        assertThat(idea.position()).isZero();
        assertThat(tour.position()).isEqualTo(1);
        assertThat(next.position()).isZero();
        assertThat(service.list(TRIP)).extracting(Activity::title).containsExactly("Fjordkurs", "Altstadt bummeln", "Bergbahn");
        assertThat(tour.tripId()).isEqualTo(TRIP);
        assertThat(tour.id()).isNotNull();
        assertThat(tour.category()).isEqualTo(ActivityCategory.OTHER);
        assertThat(tour.bookingStatus()).isEqualTo(BookingStatus.OPEN);
    }

    @Test
    void anlegenBindetKostenAnDieReisewährung() {
        Activity a = service.add(TRIP, input(START, null, "Fjordkurs", "4500", "nok", "0.085", BookingStatus.PAID));
        assertThat(a.cost().currency()).isEqualTo("NOK");
        assertThat(a.cost().exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(a.cost().inTripCurrencyAmount()).isEqualByComparingTo("382.50");
        assertThat(a.bookingStatus()).isEqualTo(BookingStatus.PAID);
    }

    @Test
    void anlegenOhneKostenLässtKostenLeer() {
        assertThat(add("Fjordkurs", START, null).cost()).isNull();
    }

    @Test
    void anlegenOhneKursFürFremdwährungWirdAbgelehnt() {
        assertThatThrownBy(() -> service.add(TRIP, input(START, null, "Fjordkurs", "4500", "NOK", null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("fehlt der Kurs");
        assertThat(store).isEmpty();
    }

    @Test
    void anlegenAußerhalbDesReisezeitraumsWirdAbgelehnt() {
        assertThatThrownBy(() -> add("Fjordkurs", START.minusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("liegt nicht im Reisezeitraum");
        assertThatThrownBy(() -> add("Fjordkurs", END.plusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("liegt nicht im Reisezeitraum");
        assertThat(store).isEmpty();
        assertThat(add("Letzter Tag", END, null).date()).isEqualTo(END);
    }

    @Test
    void anlegenOhneReisezeitraumWirdAbgelehnt() {
        facts = facts(Optional.of(new TripFact("EUR", null, null)));
        ActivityService withoutPeriod = new ActivityService(repo, facts);
        assertThatThrownBy(() -> withoutPeriod.add(TRIP, input(START, null, "Fjordkurs", null, null, null, null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("keinen Zeitraum");
    }

    @Test
    void anlegenFürUnbekannteReiseIstNichtGefunden() {
        facts = facts(Optional.empty());
        assertThatThrownBy(() -> new ActivityService(repo, facts).add(TRIP, input(START, null, "Fjordkurs", null, null, null, null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void mehrAls200AktivitätenProReiseWerdenAbgelehnt() {
        for (int i = 0; i < ActivityService.MAX_ACTIVITIES_PER_TRIP; i++) {
            add("Aktivität " + i, START, null);
        }
        assertThatThrownBy(() -> add("Noch eine", START, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Mehr als 200");
        assertThat(store).hasSize(ActivityService.MAX_ACTIVITIES_PER_TRIP);
    }

    @Test
    void ändernErsetztDieDetailsUndBehältAnlegezeitpunktUndPosition() {
        Activity first = add("Fjordkurs", START, LocalTime.of(10, 0));
        add("Danach Essen", START, null);
        Activity changed = service.update(TRIP, first.id(),
                input(START, LocalTime.of(14, 30), "Gletscherwanderung", "120", "", null, BookingStatus.BOOKED));
        assertThat(changed.id()).isEqualTo(first.id());
        assertThat(changed.createdAt()).isEqualTo(first.createdAt());
        assertThat(changed.position()).isZero();
        assertThat(changed.title()).isEqualTo("Gletscherwanderung");
        assertThat(changed.startTime()).isEqualTo(LocalTime.of(14, 30));
        assertThat(changed.bookingStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(changed.cost().currency()).isEqualTo("EUR");
        assertThat(store).hasSize(2);
        assertThat(service.list(TRIP).get(0).title()).isEqualTo("Gletscherwanderung");
    }

    @Test
    void ändernAufAnderenTagHängtAnsEndeDesNeuenTages() {
        Activity a = add("Fjordkurs", START, null);
        add("Danach Essen", START, null);
        Activity moved = service.update(TRIP, a.id(), input(START.plusDays(2), null, "Fjordkurs", null, null, null, null));
        assertThat(moved.date()).isEqualTo(START.plusDays(2));
        assertThat(moved.position()).isZero();
        assertThat(service.list(TRIP)).extracting(Activity::title).containsExactly("Danach Essen", "Fjordkurs");
    }

    @Test
    void anlegenNachLöschenVergibtKeineDoppeltePosition() {
        add("A", START, null);
        Activity middle = add("B", START, null);
        add("C", START, null);
        service.remove(TRIP, middle.id());
        Activity next = add("D", START, null);
        assertThat(next.position()).isEqualTo(3);
        assertThat(service.list(TRIP)).extracting(Activity::position).containsExactly(0, 2, 3);
    }

    @Test
    void ändernAufAnderenTagNachLöschenHängtHinterDieHöchstePosition() {
        Activity moved = add("Fjordkurs", START, null);
        Activity gone = add("Wanderung", START.plusDays(1), null);
        add("Bergbahn", START.plusDays(1), null);
        service.remove(TRIP, gone.id());
        Activity changed = service.update(TRIP, moved.id(),
                input(START.plusDays(1), null, "Fjordkurs", null, null, null, null));
        assertThat(changed.position()).isEqualTo(2);
        assertThat(service.list(TRIP)).extracting(Activity::position).containsExactly(1, 2);
    }

    @Test
    void ändernEinerAktivitätAndererReiseIstNichtGefunden() {
        Activity a = add("Fjordkurs", START, null);
        assertThatThrownBy(() -> service.update(OTHER_TRIP, a.id(), input(START, null, "Hack", null, null, null, null)))
                .isInstanceOf(ActivityNotFoundException.class);
        assertThat(store.get(a.id()).title()).isEqualTo("Fjordkurs");
    }

    @Test
    void umsortierenSetztDieReihenfolgeEinesTages() {
        Activity a = add("A", START, null);
        Activity b = add("B", START, null);
        Activity c = add("C", START, null);
        Activity otherDay = add("D", START.plusDays(1), null);
        List<Activity> ordered = service.reorder(TRIP, START, List.of(c.id(), a.id(), b.id()));
        assertThat(ordered).extracting(Activity::title).containsExactly("C", "A", "B");
        assertThat(store.get(c.id()).position()).isZero();
        assertThat(store.get(a.id()).position()).isEqualTo(1);
        assertThat(store.get(b.id()).position()).isEqualTo(2);
        assertThat(service.list(TRIP)).extracting(Activity::title).containsExactly("C", "A", "B", "D");
        assertThat(store.get(otherDay.id()).position()).isZero();
    }

    @Test
    void umsortierenLässtEinträgeMitUhrzeitVorDenIdeenStehen() {
        Activity idea = add("Idee", START, null);
        Activity timed = add("Mit Uhrzeit", START, LocalTime.of(10, 0));
        Activity earlier = add("Früher", START, LocalTime.of(8, 30));
        List<Activity> ordered = service.reorder(TRIP, START, List.of(idea.id(), timed.id(), earlier.id()));
        assertThat(ordered).extracting(Activity::title).containsExactly("Früher", "Mit Uhrzeit", "Idee");
        assertThat(ordered).extracting(Activity::position).containsExactly(2, 1, 0);
        assertThat(service.list(TRIP)).extracting(Activity::title).containsExactly("Früher", "Mit Uhrzeit", "Idee");
    }

    @Test
    void umsortierenMitUnpassenderListeWirdAbgelehnt() {
        Activity a = add("A", START, null);
        Activity b = add("B", START, null);
        Activity c = add("C", START, null);
        for (List<UUID> ids : List.of(List.of(a.id(), b.id()), List.of(a.id(), b.id(), c.id(), UUID.randomUUID()),
                List.of(a.id(), b.id(), a.id(), c.id()))) {
            assertThatThrownBy(() -> service.reorder(TRIP, START, ids))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Reihenfolge passt nicht");
        }
        assertThat(new ArrayList<>(store.values())).extracting(Activity::title).containsExactly("A", "B", "C");
    }

    @Test
    void löschenEntferntNurDieEigeneAktivität() {
        Activity a = add("Fjordkurs", START, null);
        add("Bergbahn", START, null);
        assertThatThrownBy(() -> service.remove(OTHER_TRIP, a.id())).isInstanceOf(ActivityNotFoundException.class);
        service.remove(TRIP, a.id());
        assertThat(service.list(TRIP)).extracting(Activity::title).containsExactly("Bergbahn");
    }

    @Test
    void reiseLöschenRäumtNurDieseReiseAuf() {
        Activity own = add("Fjordkurs", START, null);
        Activity foreign = service.add(OTHER_TRIP, input(START, null, "Anderer Trip", null, null, null, null));
        service.deleteByTrip(TRIP);
        assertThat(store).containsKey(foreign.id()).doesNotContainKey(own.id());
        service.deleteByTrip(TRIP);
        assertThat(store).hasSize(1);
    }

    /** Eckdaten genau einer Reise; der Port hat seit #56 zwei Methoden, ein Lambda reicht daher nicht mehr. */
    private static TripFacts facts(Optional<TripFact> fact) {
        return new TripFacts() {
            @Override
            public Optional<TripFact> factOf(UUID tripId) {
                return fact;
            }

            @Override
            public List<UUID> allTripIds() {
                return List.of();
            }
        };
    }
}
