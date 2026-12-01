package com.dmnkels.vacationplanner.costsplit.application;

import com.dmnkels.vacationplanner.common.domain.CostSplitSource;
import com.dmnkels.vacationplanner.common.domain.SplitCost;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.costsplit.domain.CostSplitCalculator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Kostenverteilung einer Reise (#27): fragt bei jedem Lesen alle Quellen (Kostenpositionen, Ausgaben) und die
 * Teilnehmer ab – es gibt keinen eigenen Datenbestand, eine Änderung an der Quelle steht sofort in allen Summen
 * (ADR-0020). Der Sparvorschlag nutzt den Reisebeginn als Frist.
 */
@Service
public class CostSplitService {
    private final List<CostSplitSource> sources;
    private final TripAccess access;
    private final TripFacts trips;
    private final Clock clock;

    public CostSplitService(List<CostSplitSource> sources, TripAccess access, TripFacts trips, Clock clock) {
        this.sources = sources;
        this.access = access;
        this.trips = trips;
        this.clock = clock;
    }

    /** Die Verteilung der Reise; lesend für jeden Teilnehmer. */
    @Transactional(readOnly = true)
    public CostSplitCalculator.Result split(UUID tripId) {
        List<UUID> participants = access.participantIdsOf(tripId);
        List<SplitCost> costs = sources.stream().flatMap(source -> source.costsOf(tripId).stream()).toList();
        TripFact fact = trips.factOfOrDefault(tripId);
        LocalDate today = LocalDate.now(clock);
        return CostSplitCalculator.calculate(costs, participants, today, fact.startDate());
    }

    public TripFact factsOf(UUID tripId) {
        return trips.factOfOrDefault(tripId);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }
}
