package com.dmnkels.vacationplanner.itinerary.infrastructure.persistence;

import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RouteCost;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.RouteRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class RouteRepositoryImpl implements RouteRepository {

    private final RouteJpaRepository jpa;

    public RouteRepositoryImpl(RouteJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Route save(Route r) {
        RouteEntity e = jpa.findById(r.id()).orElseGet(RouteEntity::new);
        e.setId(r.id());
        e.setTripId(r.tripId());
        e.setMode(r.mode());
        RoutePlace from = r.from();
        e.setFromCode(from.code());
        e.setFromName(from.name());
        e.setFromCity(from.city());
        e.setFromLatitude(from.latitude());
        e.setFromLongitude(from.longitude());
        e.setFromResolved(from.resolved());
        RoutePlace to = r.to();
        e.setToCode(to.code());
        e.setToName(to.name());
        e.setToCity(to.city());
        e.setToLatitude(to.latitude());
        e.setToLongitude(to.longitude());
        e.setToResolved(to.resolved());
        e.setDepartureLocal(r.departureAt().toLocalDateTime());
        e.setDepartureOffset(offsetId(r.departureAt().getOffset()));
        e.setArrivalLocal(r.arrivalAt().toLocalDateTime());
        e.setArrivalOffset(offsetId(r.arrivalAt().getOffset()));
        e.setNumber(r.number());
        e.setBookingReference(r.bookingReference());
        e.setSeat(r.seat());
        e.setLuggage(r.luggage());
        RouteCost cost = r.cost();
        e.setCostAmount(cost == null ? null : cost.amount());
        e.setCostCurrency(cost == null ? null : cost.currency());
        e.setCostExchangeRate(cost == null ? null : cost.exchangeRate());
        e.setLink(r.link());
        e.setNotes(r.notes());
        e.setCreatedAt(r.createdAt());
        return toDomain(jpa.save(e));
    }

    @Override
    public Optional<Route> findById(UUID id) {
        return jpa.findById(id).map(RouteRepositoryImpl::toDomain);
    }

    /**
     * Chronologisch nach dem echten Abfahrtszeitpunkt (Instant), dann Anlegezeitpunkt und ID. Die Sortierung
     * läuft im Speicher, weil Wanduhrzeiten mit unterschiedlichem Offset in der Datenbank nicht vergleichbar
     * sind und eine Reise höchstens 100 Strecken hat.
     */
    @Override
    public List<Route> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream()
                .map(RouteRepositoryImpl::toDomain)
                .sorted(Comparator.comparing(Route::departureAt)
                        .thenComparing(Route::createdAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Route::id))
                .toList();
    }

    @Override
    public List<Route> findByTripIdOnDay(UUID tripId, LocalDate day) {
        return findByTripId(tripId).stream().filter(r -> r.isOn(day)).toList();
    }

    @Override
    public long countByTripId(UUID tripId) {
        return jpa.countByTripId(tripId);
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    /** Offsets immer als ±HH:MM – auch UTC („Z“) – damit die Datenbank sie als Interval rechnen kann. */
    private static String offsetId(ZoneOffset offset) {
        return "Z".equals(offset.getId()) ? "+00:00" : offset.getId();
    }

    private static Route toDomain(RouteEntity e) {
        RouteCost cost = e.getCostAmount() == null && e.getCostCurrency() == null
                ? null
                : new RouteCost(e.getCostAmount(), e.getCostCurrency(), e.getCostExchangeRate());
        return new Route(e.getId(), e.getTripId(), e.getMode(),
                new RoutePlace(e.getFromCode(), e.getFromName(), e.getFromCity(), e.getFromLatitude(),
                        e.getFromLongitude(), e.isFromResolved()),
                new RoutePlace(e.getToCode(), e.getToName(), e.getToCity(), e.getToLatitude(),
                        e.getToLongitude(), e.isToResolved()),
                e.getDepartureLocal().atOffset(ZoneOffset.of(e.getDepartureOffset())),
                e.getArrivalLocal().atOffset(ZoneOffset.of(e.getArrivalOffset())),
                e.getNumber(), e.getBookingReference(), e.getSeat(),
                e.getLuggage(), cost, e.getLink(), e.getNotes(), e.getCreatedAt());
    }
}
