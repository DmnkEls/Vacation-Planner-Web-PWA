package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import com.dmnkels.vacationplanner.trips.domain.PeriodOption;
import com.dmnkels.vacationplanner.trips.domain.TripPeriodOptionRepository;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Adapter für den Port {@link TripPeriodOptionRepository} (Spring Data JPA). */
@Repository
public class TripPeriodOptionRepositoryImpl implements TripPeriodOptionRepository {

    private final TripPeriodOptionJpaRepository jpa;

    public TripPeriodOptionRepositoryImpl(TripPeriodOptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<PeriodOption> findByTripId(UUID tripId) {
        return jpa.findByTripIdOrderByStartDateAscIdAsc(tripId).stream().map(TripPeriodOptionRepositoryImpl::toDomain).toList();
    }

    @Override
    public Map<UUID, List<PeriodOption>> findByTripIds(Collection<UUID> tripIds) {
        Map<UUID, List<PeriodOption>> byTrip = new LinkedHashMap<>();
        if (tripIds == null || tripIds.isEmpty()) {
            return byTrip;
        }
        for (TripPeriodOptionEntity e : jpa.findByTripIdIn(tripIds)) {
            byTrip.computeIfAbsent(e.getTripId(), id -> new ArrayList<>()).add(toDomain(e));
        }
        return byTrip;
    }

    @Override
    public void replaceAll(UUID tripId, List<PeriodOption> options) {
        // Erst löschen und flushen, sonst führte Hibernate die Inserts vor den Deletes aus
        // (gleiche Primärschlüssel) – das wäre ein Unique-Key-Verstoß.
        jpa.deleteByTripId(tripId);
        jpa.flush();
        jpa.saveAllAndFlush(options.stream()
                .map(o -> new TripPeriodOptionEntity(o.id(), tripId, o.startDate(), o.endDate(), o.preferred()))
                .toList());
    }

    @Override
    public void deleteAll(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private static PeriodOption toDomain(TripPeriodOptionEntity e) {
        return new PeriodOption(e.getId(), e.getStartDate(), e.getEndDate(), e.isPreferred());
    }
}
