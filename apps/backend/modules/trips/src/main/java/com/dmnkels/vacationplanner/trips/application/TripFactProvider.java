package com.dmnkels.vacationplanner.trips.application;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.domain.PeriodOption;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripPeriodOptionRepository;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

import java.util.Optional;
import java.util.UUID;

/** Stellt die Eckdaten einer Reise über den common-Port bereit (ADR-0002: andere Module kennen trips nicht). */
@Service
public class TripFactProvider implements TripFacts {

    private final TripRepository trips;
    private final TripPeriodOptionRepository periods;
    private final TripAccess access;

    public TripFactProvider(TripRepository trips, TripPeriodOptionRepository periods, TripAccess access) {
        this.trips = trips;
        this.periods = periods;
        this.access = access;
    }

    @Override
    public Optional<TripFact> factOf(UUID tripId) {
        return trips.findById(tripId)
                .map(t -> new TripFact(t.getCurrency(), t.getStartDate(), t.getEndDate()));
    }

    @Override
    public Optional<Destination> destinationOf(UUID tripId) {
        return trips.findById(tripId)
                .filter(t -> t.getLatitude() != null && t.getLongitude() != null)
                .map(t -> new Destination(t.getLatitude(), t.getLongitude()));
    }

    @Override
    public List<UUID> allTripIds() {
        return trips.findAll().stream().map(Trip::getId).toList();
    }

    /** Reisen mit festem Zeitraum (#33): alles außer Ideen – archivierte Reisen zählen mit, die Tage waren frei. */
    @Override
    public List<TripOutline> fixedTripsOf(UUID userId) {
        return trips.findAllById(access.tripIdsOf(userId)).stream()
                .filter(t -> t.getStatus() != TripStatus.IDEA && t.getStartDate() != null && t.getEndDate() != null)
                .map(t -> outline(t, List.of()))
                .sorted(Comparator.comparing(o -> o.fact().startDate()))
                .toList();
    }

    @Override
    public Optional<TripOutline> outlineOf(UUID tripId) {
        return trips.findById(tripId).map(t -> outline(t, periods.findByTripId(tripId)));
    }

    private static TripOutline outline(Trip trip, List<PeriodOption> options) {
        List<TripOutline.PeriodOptionFact> facts = options.stream()
                .map(o -> new TripOutline.PeriodOptionFact(o.id(), o.startDate(), o.endDate(), o.preferred()))
                .toList();
        return new TripOutline(trip.getId(), trip.getTitle(),
                new TripFact(trip.getCurrency(), trip.getStartDate(), trip.getEndDate()), facts);
    }
}
