package com.dmnkels.vacationplanner.expenses.application;

import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.ExpenseRepository;
import com.dmnkels.vacationplanner.expenses.domain.Transfer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExpenseServiceTest {

    static final class InMemoryExpenses implements ExpenseRepository {
        final Map<UUID, Expense> rows = new LinkedHashMap<>();

        @Override
        public Expense save(Expense expense) {
            rows.put(expense.id(), expense);
            return expense;
        }

        @Override
        public List<Expense> findByTripId(UUID tripId) {
            return rows.values().stream().filter(e -> e.tripId().equals(tripId)).toList();
        }

        @Override
        public Optional<Expense> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public void deleteById(UUID id) {
            rows.remove(id);
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            rows.values().removeIf(e -> e.tripId().equals(tripId));
        }
    }

    /** 23:30 UTC ist in Berlin schon der nächste Tag (#80). */
    private static final Clock LATE_EVENING_UTC =
            Clock.fixed(Instant.parse("2027-06-14T23:30:00Z"), ZoneId.of("Europe/Berlin"));

    private final InMemoryExpenses repo = new InMemoryExpenses();
    private final ExpenseService service = new ExpenseService(repo, LATE_EVENING_UTC);
    private final UUID trip = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();

    @Test
    void rejectsMissingZeroAndNegativeAmounts() {
        assertThatThrownBy(() -> service.record(trip, anna, null, "x", null, List.of(anna)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.record(trip, anna, BigDecimal.ZERO, "x", null, List.of(anna)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.record(trip, anna, new BigDecimal("-5"), "x", null, List.of(anna)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(repo.rows).isEmpty();
    }

    @Test
    void withoutParticipantsThePayerCarriesTheExpenseAlone() {
        Expense e = service.record(trip, anna, new BigDecimal("12.00"), "Eis", null, null);
        assertThat(e.participants()).containsExactly(anna);
        assertThat(service.record(trip, anna, BigDecimal.ONE, "x", null, List.of()).participants()).containsExactly(anna);
    }

    @Test
    void duplicateParticipantsCountOnce() {
        Expense e = service.record(trip, anna, new BigDecimal("30.00"), "Taxi", null, List.of(anna, ben, ben));
        assertThat(e.participants()).containsExactly(anna, ben);
        assertThat(service.balances(trip).get(ben)).isEqualByComparingTo("-15.00");
    }

    @Test
    void missingDateMeansTodayInTheAppTimeZone() {
        Expense e = service.record(trip, anna, BigDecimal.TEN, "x", null, List.of(anna));
        assertThat(e.date()).isEqualTo(LocalDate.of(2027, 6, 15));
        LocalDate given = LocalDate.of(2027, 1, 2);
        assertThat(service.record(trip, anna, BigDecimal.TEN, "x", given, List.of(anna)).date()).isEqualTo(given);
    }

    @Test
    void removingAnExpenseOfAnotherTripIsNotFound() {
        Expense e = service.record(trip, anna, BigDecimal.TEN, "x", null, List.of(anna, ben));
        UUID otherTrip = UUID.randomUUID();

        assertThatThrownBy(() -> service.remove(otherTrip, e.id())).isInstanceOf(ExpenseNotFoundException.class);
        assertThatThrownBy(() -> service.remove(trip, UUID.randomUUID())).isInstanceOf(ExpenseNotFoundException.class);
        assertThat(repo.rows).containsKey(e.id());

        service.remove(trip, e.id());
        assertThat(repo.rows).isEmpty();
    }

    @Test
    void balancesAndSettlementsOnlyConsiderTheTrip() {
        service.record(trip, anna, new BigDecimal("40.00"), "Essen", null, List.of(anna, ben));
        service.record(UUID.randomUUID(), ben, new BigDecimal("999.00"), "fremd", null, List.of(anna, ben));

        Map<UUID, BigDecimal> balances = service.balances(trip);
        assertThat(balances.get(anna)).isEqualByComparingTo("20.00");
        assertThat(balances.get(ben)).isEqualByComparingTo("-20.00");

        List<Transfer> transfers = service.settlements(trip);
        assertThat(transfers).hasSize(1);
        assertThat(transfers.get(0).from()).isEqualTo(ben);
        assertThat(transfers.get(0).to()).isEqualTo(anna);
        assertThat(transfers.get(0).amount()).isEqualByComparingTo("20.00");
    }

    @Test
    void deletingATripRemovesOnlyItsExpenses() {
        UUID other = UUID.randomUUID();
        service.record(trip, anna, BigDecimal.TEN, "x", null, null);
        service.record(other, anna, BigDecimal.TEN, "y", null, null);

        service.deleteByTrip(trip);
        service.deleteByTrip(trip);

        assertThat(service.findByTrip(trip)).isEmpty();
        assertThat(service.findByTrip(other)).hasSize(1);
    }
}
