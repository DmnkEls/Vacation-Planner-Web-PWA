package com.dmnkels.vacationplanner.costsplit.application;

import com.dmnkels.vacationplanner.common.domain.CostDistribution;
import com.dmnkels.vacationplanner.common.domain.CostSplitSource;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Der Dienst fragt alle Quellen, die Teilnehmer und die Eckdaten ab – bei jedem Lesen neu (ADR-0020). */
class CostSplitServiceTest {
    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BEN = UUID.randomUUID();

    @Test
    void asksEverySourceAndTheParticipantsOnEveryRead() {
        TripAccess access = mock(TripAccess.class);
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ANNA, BEN));
        TripFacts trips = tripFacts(new TripFact("EUR", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 10)));
        CostSplitSource budget = trip -> List.of(new SplitCost(UUID.randomUUID(), "BUDGET", "Hotel", bd("300"), bd("0"), Map.of(), CostDistribution.EQUAL));
        CostSplitSource expenses = trip -> List.of(new SplitCost(UUID.randomUUID(), "EXPENSE", "Essen", bd("30"), bd("30"), Map.of(BEN, bd("30")), CostDistribution.EQUAL));
        CostSplitService service = new CostSplitService(List.of(budget, expenses), access, trips,
                Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneId.of("UTC")));

        var result = service.split(TRIP);

        assertThat(result.persons()).hasSize(2);
        assertThat(result.persons().get(0).share()).isEqualByComparingTo("165"); // 150 + 15
        assertThat(result.persons().get(1).paid()).isEqualByComparingTo("30");
        // Sparziel je Person (ADR-0020): Anna hat nichts gezahlt → 165; Ben hat 30 gezahlt, davon 15 für andere → 150 offen
        assertThat(result.persons().get(0).savingsTarget()).isEqualByComparingTo("165.00");
        assertThat(result.persons().get(0).savingsRate()).isEqualByComparingTo("41.25"); // 165 / 4 Monate (Dez–März) bis 1. März
        assertThat(result.persons().get(1).savingsTarget()).isEqualByComparingTo("150.00");
        assertThat(result.persons().get(1).savingsRate()).isEqualByComparingTo("37.50");
        assertThat(service.today()).isEqualTo(LocalDate.of(2026, 11, 29));
        assertThat(service.factsOf(TRIP).currency()).isEqualTo("EUR");
    }

    @Test
    void withoutSourcesOnlyTheParticipantsRemain() {
        TripAccess access = mock(TripAccess.class);
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ANNA));
        CostSplitService service = new CostSplitService(List.of(), access, tripFacts(null),
                Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneId.of("UTC")));

        var result = service.split(TRIP);

        assertThat(result.persons()).extracting(p -> p.userId()).containsExactly(ANNA);
        assertThat(result.persons().get(0).share()).isEqualByComparingTo("0");
        assertThat(result.persons().get(0).savingsRate()).isNull(); // keine Eckdaten → kein Reisebeginn
    }

    /** Eckdaten genau einer Reise; der Port hat seit #56 zwei Methoden, der Erinnerungslauf gehört nicht hierher. */
    private static TripFacts tripFacts(TripFact fact) {
        return new TripFacts() {
            @Override
            public Optional<TripFact> factOf(UUID tripId) {
                return Optional.ofNullable(fact);
            }

            @Override
            public List<UUID> allTripIds() {
                return List.of();
            }
        };
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
