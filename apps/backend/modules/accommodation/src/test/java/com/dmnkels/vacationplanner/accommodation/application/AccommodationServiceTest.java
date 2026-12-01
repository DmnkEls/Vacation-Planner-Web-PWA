package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripWriteLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccommodationServiceTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID OTHER_TRIP = UUID.randomUUID();
    private static final LocalDate TRIP_START = LocalDate.of(2027, 6, 14);
    private static final LocalDate TRIP_END = LocalDate.of(2027, 6, 28);

    private final TripFacts trips = mock(TripFacts.class);
    private final TripWriteLock lock = mock(TripWriteLock.class);
    private final InMemoryOptions options = new InMemoryOptions();
    private final AccommodationService service = new AccommodationService(options, trips, lock);

    @BeforeEach
    void tripWithoutPeriodByDefault() {
        when(trips.factOfOrDefault(any())).thenReturn(new TripFact("EUR", null, null));
    }

    @Test
    void writesLockTheTripRowBeforeTheyReadOrSaveAndReadsDoNot() {
        // Reihenfolge mitzeichnen: die Sperre muss vor jedem Lesen/Speichern kommen, Lesen sperrt nicht.
        doAnswer(invocation -> {
            options.events.add("lock");
            return null;
        }).when(lock).acquire(TRIP);

        AccommodationOption first = service.add(TRIP,
                input("Fjordhus", new BigDecimal("120"), PriceUnit.PER_NIGHT, 3, null, null));
        service.update(TRIP, first.id(),
                input("Hytte", new BigDecimal("125"), PriceUnit.PER_NIGHT, 3, null, null));
        service.changeStatus(TRIP, first.id(), OptionStatus.FAVORITE);
        service.reorder(TRIP, List.of(first.id()));
        service.list(TRIP);
        service.remove(TRIP, first.id());

        assertThat(options.events).containsExactly(
                "lock", "count", "find", "find", "save",   // add: Limit, größte Position, speichern
                "lock", "find", "save",                     // update
                "lock", "find", "save",                     // changeStatus
                "lock", "find",                             // reorder (Position unverändert → kein save)
                "find",                                     // list liest nur
                "lock", "find", "delete");                  // remove
    }

    @Test
    void addAppendsNewOptionsAtTheEndOfTheOrder() {
        AccommodationOption first = service.add(TRIP,
                input("Fjordhus", new BigDecimal("120"), PriceUnit.PER_NIGHT, 3, null, null));
        AccommodationOption second = service.add(TRIP, input("Hytte", new BigDecimal("100"), PriceUnit.TOTAL, null, null,
                null, stay("2027-06-14", "2027-06-17")));

        assertThat(first.position()).isEqualTo(1);
        assertThat(second.position()).isEqualTo(2);
        assertThat(second.status()).isEqualTo(OptionStatus.WATCHING);
        assertThat(second.board()).isEqualTo(Board.NONE);
        assertThat(second.stay().nights()).isEqualTo(3);
        assertThat(first.stay()).isEqualTo(StayDetails.NONE);
        assertThat(first.price().currency()).isEqualTo("EUR");
        assertThat(first.price().exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(first.price().total()).isEqualByComparingTo("360");
    }

    @Test
    void foreignCurrencyIsStoredWithItsRate() {
        AccommodationOption saved = service.add(TRIP,
                input("Hytte", new BigDecimal("4500"), PriceUnit.TOTAL, 3, "NOK", new BigDecimal("0.085")));

        assertThat(saved.price().currency()).isEqualTo("NOK");
        assertThat(saved.price().exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(saved.price().totalInTripCurrency()).isEqualByComparingTo("382.50");
    }

    @Test
    void addRejectsAForeignCurrencyWithoutRate() {
        assertThatThrownBy(() -> service.add(TRIP,
                input("Hytte", new BigDecimal("4500"), PriceUnit.TOTAL, 3, "NOK", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs");
        assertThat(options.countByTripId(TRIP)).isZero();
    }

    @Test
    void addStopsAtTheOptionsLimit() {
        for (int i = 0; i < AccommodationService.MAX_OPTIONS_PER_TRIP; i++) {
            service.add(TRIP, input("Option " + i, new BigDecimal("100"), PriceUnit.TOTAL, null, null, null));
        }

        assertThatThrownBy(() -> service.add(TRIP,
                input("Zu viel", new BigDecimal("100"), PriceUnit.TOTAL, null, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(String.valueOf(AccommodationService.MAX_OPTIONS_PER_TRIP));
        assertThat(options.countByTripId(TRIP)).isEqualTo(AccommodationService.MAX_OPTIONS_PER_TRIP);
    }

    @Test
    void updateReplacesDetailsButKeepsStatusPositionAndCreatedAt() {
        AccommodationOption current = stored(TRIP, OptionStatus.BOOKED, "Fjordhus", stay("2027-06-14", "2027-06-17"));

        AccommodationOption updated = service.update(TRIP, current.id(),
                input("Fjordhus Cabin", new BigDecimal("130"), PriceUnit.PER_NIGHT, 4, null, null,
                        stay("2027-06-14", "2027-06-18")));

        assertThat(updated.id()).isEqualTo(current.id());
        assertThat(updated.name()).isEqualTo("Fjordhus Cabin");
        assertThat(updated.price().total()).isEqualByComparingTo("520");
        assertThat(updated.status()).isEqualTo(OptionStatus.BOOKED);
        assertThat(updated.position()).isEqualTo(1);
        assertThat(updated.createdAt()).isEqualTo(Instant.EPOCH);
        assertThat(updated.stay().nights()).isEqualTo(4);
    }

    @Test
    void optionsOfAnotherTripDoNotExist() {
        AccommodationOption foreign = stored(OTHER_TRIP, OptionStatus.WATCHING, "Fremd", StayDetails.NONE);
        AccommodationOptionInput in = input("Neu", null, null, null, null, null);

        assertThatThrownBy(() -> service.update(TRIP, foreign.id(), in))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        assertThatThrownBy(() -> service.changeStatus(TRIP, foreign.id(), OptionStatus.BOOKED))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        assertThatThrownBy(() -> service.remove(TRIP, foreign.id()))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        assertThatThrownBy(() -> service.reorder(TRIP, List.of(foreign.id())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(options.findById(foreign.id())).isPresent();
    }

    @Test
    void changeStatusAllowsEveryTransition() {
        AccommodationOption current = stored(TRIP, OptionStatus.WATCHING, "Fjordhus", stay("2027-06-14", "2027-06-17"));

        assertThat(service.changeStatus(TRIP, current.id(), OptionStatus.BOOKED).status())
                .isEqualTo(OptionStatus.BOOKED);
        assertThat(service.changeStatus(TRIP, current.id(), OptionStatus.DISCARDED).status())
                .isEqualTo(OptionStatus.DISCARDED);
    }

    @Test
    void bookingNeedsACheckInAndCheckOut() {
        AccommodationOption current = stored(TRIP, OptionStatus.WATCHING, "Fjordhus", StayDetails.NONE);

        assertThatThrownBy(() -> service.changeStatus(TRIP, current.id(), OptionStatus.BOOKED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Check-in und Check-out");
        assertThat(options.findById(current.id()).orElseThrow().status()).isEqualTo(OptionStatus.WATCHING);
        assertThat(service.changeStatus(TRIP, current.id(), OptionStatus.FAVORITE).status())
                .isEqualTo(OptionStatus.FAVORITE);
    }

    @Test
    void bookedStaysLieInsideTheTripPeriod() {
        when(trips.factOfOrDefault(TRIP)).thenReturn(new TripFact("EUR", TRIP_START, TRIP_END));
        AccommodationOption outside = stored(TRIP, OptionStatus.WATCHING, "Früh ankommen", stay("2027-06-10", "2027-06-20"));

        assertThatThrownBy(() -> service.changeStatus(TRIP, outside.id(), OptionStatus.BOOKED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reisezeitraum")
                .hasMessageContaining("14.06.2027 bis 28.06.2027");

        AccommodationOption exact = stored(TRIP, OptionStatus.WATCHING, "Pünktlich", stay("2027-06-14", "2027-06-28"));
        assertThat(service.changeStatus(TRIP, exact.id(), OptionStatus.BOOKED).status())
                .isEqualTo(OptionStatus.BOOKED);
    }

    @Test
    void tripsWithoutPeriodAcceptAnyStay() {
        AccommodationOption option = stored(TRIP, OptionStatus.WATCHING, "Irgendwann", stay("2027-01-01", "2027-01-05"));

        assertThat(service.changeStatus(TRIP, option.id(), OptionStatus.BOOKED).status())
                .isEqualTo(OptionStatus.BOOKED);
    }

    @Test
    void bookedStaysMustNotOverlap() {
        stored(TRIP, OptionStatus.BOOKED, "Fjordhus", timed("2027-06-14", "2027-06-17"));

        // Optionen, die nur zur Wahl stehen, dürfen überschneiden – genau dafür werden sie verglichen.
        AccommodationOption watching = service.add(TRIP, input("Hytte", new BigDecimal("90"), PriceUnit.TOTAL, null, null,
                null, timed("2027-06-15", "2027-06-18")));
        assertThatThrownBy(() -> service.changeStatus(TRIP, watching.id(), OptionStatus.BOOKED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Fjordhus");
        assertThat(options.findById(watching.id()).orElseThrow().status()).isEqualTo(OptionStatus.WATCHING);

        // Am selben Tag aus- und einchecken ist keine Überschneidung.
        AccommodationOption turnover = service.add(TRIP, input("Hytte", new BigDecimal("90"), PriceUnit.TOTAL, null, null,
                null, timed("2027-06-17", "2027-06-20")));
        assertThat(service.changeStatus(TRIP, turnover.id(), OptionStatus.BOOKED).status())
                .isEqualTo(OptionStatus.BOOKED);
    }

    @Test
    void reorderStoresTheNewOrderAndKeepsItContiguous() {
        AccommodationOption a = stored(TRIP, OptionStatus.WATCHING, "A", StayDetails.NONE);
        AccommodationOption b = stored(TRIP, OptionStatus.WATCHING, "B", StayDetails.NONE);
        AccommodationOption c = stored(TRIP, OptionStatus.WATCHING, "C", StayDetails.NONE);

        service.reorder(TRIP, List.of(c.id(), a.id(), b.id()));

        assertThat(options.findByTripId(TRIP)).extracting(AccommodationOption::name).containsExactly("C", "A", "B");
        assertThat(options.findByTripId(TRIP)).extracting(AccommodationOption::position).containsExactly(1, 2, 3);

        assertThatThrownBy(() -> service.reorder(TRIP, List.of(a.id(), b.id())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reihenfolge");
        assertThatThrownBy(() -> service.reorder(TRIP, List.of(c.id(), a.id(), a.id())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.reorder(TRIP, List.of(c.id(), a.id(), b.id(), UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(options.findByTripId(TRIP)).extracting(AccommodationOption::name).containsExactly("C", "A", "B");

        // Nach dem Löschen rückt nichts um; eine neue Option kommt ans Ende.
        service.remove(TRIP, a.id());
        assertThat(options.findByTripId(TRIP)).extracting(AccommodationOption::position).containsExactly(1, 3);
        assertThat(service.add(TRIP, input("D", new BigDecimal("50"), PriceUnit.TOTAL, null, null, null)).position())
                .isEqualTo(4);
    }

    @Test
    void bookedOptionsCannotBeDeleted() {
        AccommodationOption booked = stored(TRIP, OptionStatus.BOOKED, "Fjordhus", stay("2027-06-14", "2027-06-17"));

        assertThatThrownBy(() -> service.remove(TRIP, booked.id()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("gebucht");
        assertThat(options.countByTripId(TRIP)).isEqualTo(1);
    }

    @Test
    void otherOptionsCanBeDeleted() {
        AccommodationOption discarded = stored(TRIP, OptionStatus.DISCARDED, "Quinta", StayDetails.NONE);

        service.remove(TRIP, discarded.id());

        assertThat(options.findById(discarded.id())).isEmpty();
    }

    @Test
    void bookedOptionsCountAsAccommodationsOfTheTrip() {
        stored(TRIP, OptionStatus.BOOKED, "Fjordhus", stay("2027-06-14", "2027-06-17"));
        stored(TRIP, OptionStatus.WATCHING, "Hytte", StayDetails.NONE);

        assertThat(service.countAccommodations(TRIP)).isEqualTo(1);
        assertThat(service.countRoutes(TRIP)).isZero();
    }

    @Test
    void deleteByTripRemovesEverything() {
        stored(TRIP, OptionStatus.BOOKED, "Fjordhus", stay("2027-06-14", "2027-06-17"));
        AccommodationOption other = stored(OTHER_TRIP, OptionStatus.WATCHING, "Fremd", StayDetails.NONE);

        service.deleteByTrip(TRIP);

        assertThat(options.countByTripId(TRIP)).isZero();
        assertThat(options.findById(other.id())).isPresent();
    }

    private static AccommodationOptionInput input(String name, BigDecimal amount, PriceUnit unit, Integer nights,
                                                  String currency, BigDecimal rate) {
        return input(name, amount, unit, nights, currency, rate, StayDetails.NONE);
    }

    private static AccommodationOptionInput input(String name, BigDecimal amount, PriceUnit unit, Integer nights,
                                                  String currency, BigDecimal rate, StayDetails stay) {
        return new AccommodationOptionInput(name, "Bergen", null, null, null, amount, unit, nights, currency, rate,
                null, null, null, null, stay);
    }

    private static StayDetails stay(String checkIn, String checkOut) {
        return new StayDetails(LocalDate.parse(checkIn), null, LocalDate.parse(checkOut), null,
                null, null, null, null, null);
    }

    private static StayDetails timed(String checkIn, String checkOut) {
        return new StayDetails(LocalDate.parse(checkIn), LocalTime.of(15, 0), LocalDate.parse(checkOut),
                LocalTime.of(11, 0), null, null, null, null, null);
    }

    /** Legt eine Option direkt im Speicher ab – Anlegezeitpunkt Epoch, damit er bei Änderungen sichtbar bleibt. */
    private AccommodationOption stored(UUID tripId, OptionStatus status, String name, StayDetails stay) {
        OptionPrice price = OptionPrice.of(new BigDecimal("120"), PriceUnit.PER_NIGHT, 3, "EUR", null)
                .inTripCurrency("EUR");
        return options.save(new AccommodationOption(UUID.randomUUID(), tripId, name, null, null, null, null, price,
                null, null, Board.NONE, null, stay, (int) options.countByTripId(tripId) + 1, status, Instant.EPOCH));
    }

    /** Kleiner In-Memory-Speicher – für Service-Tests ohne Datenbank, sortiert wie das echte Repository. */
    private static final class InMemoryOptions implements AccommodationOptionRepository {

        private final Map<UUID, AccommodationOption> rows = new LinkedHashMap<>();
        /** Aufruf-Reihenfolge (für den Test der Schreibsperre). */
        final List<String> events = new ArrayList<>();

        @Override
        public AccommodationOption save(AccommodationOption option) {
            events.add("save");
            rows.put(option.id(), option);
            return option;
        }

        @Override
        public Optional<AccommodationOption> findById(UUID id) {
            events.add("find");
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public List<AccommodationOption> findByTripId(UUID tripId) {
            events.add("find");
            return rows.values().stream()
                    .filter(o -> o.tripId().equals(tripId))
                    .sorted(Comparator.comparingInt(AccommodationOption::position)
                            .thenComparing(AccommodationOption::createdAt))
                    .toList();
        }

        @Override
        public long countByTripId(UUID tripId) {
            events.add("count");
            return findByTripId(tripId).size();
        }

        @Override
        public long countBookedByTripId(UUID tripId) {
            return findByTripId(tripId).stream().filter(AccommodationOption::isBooked).count();
        }

        @Override
        public void deleteById(UUID id) {
            events.add("delete");
            rows.remove(id);
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            rows.values().removeIf(o -> o.tripId().equals(tripId));
        }
    }
}
