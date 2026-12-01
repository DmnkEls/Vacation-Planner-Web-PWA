package com.dmnkels.vacationplanner.trips.infrastructure.persistence;

import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import com.dmnkels.vacationplanner.trips.domain.TripRepository;
import com.dmnkels.vacationplanner.trips.domain.TripStatus;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter: implementiert den Domain-Port {@link TripRepository} mit Spring Data JPA.
 * Mapping Entity ↔ Domain bewusst händisch (klarer Trennstrich Domäne/JPA).
 */
@Repository
public class TripRepositoryImpl implements TripRepository {

    private final TripJpaRepository jpa;

    public TripRepositoryImpl(TripJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Trip save(Trip trip) {
        // saveAndFlush: die neue Version steht sofort in der Antwort
        return toDomain(jpa.saveAndFlush(toEntity(trip)));
    }

    @Override
    public Optional<Trip> findById(UUID id) {
        return jpa.findById(id).map(this::toDomain);
    }

    @Override
    public void lockById(UUID id) {
        jpa.findByIdForUpdate(id);
    }

    @Override
    public List<Trip> findAll() {
        return jpa.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public List<Trip> findAllById(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return jpa.findAllById(ids).stream().map(this::toDomain).toList();
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public boolean existsById(UUID id) {
        return jpa.existsById(id);
    }

    // --- mapping ---

    private Trip toDomain(TripEntity e) {
        PaymentTermsEmbeddable p = e.getPaymentTerms();
        PaymentTerms terms = (p == null)
                ? PaymentTerms.empty()
                : new PaymentTerms(p.getDepositAmount(), p.getDepositPercent(), p.getDepositDueDate(),
                p.getBalanceAmount(), p.getBalanceDueDate());
        return Trip.rehydrate(
                e.getId(), e.getTitle(), e.getDestination(),
                e.getStartDate(), e.getEndDate(),
                TripStatus.valueOf(e.getStatus()), e.getCurrency(), e.getOrganizerId(), terms,
                e.getLatitude(), e.getLongitude(), e.getVersion());
    }

    private TripEntity toEntity(Trip trip) {
        TripEntity e = new TripEntity();
        e.setId(trip.getId());
        e.setTitle(trip.getTitle());
        e.setDestination(trip.getDestination());
        e.setStartDate(trip.getStartDate());
        e.setEndDate(trip.getEndDate());
        e.setStatus(trip.getStatus().name());
        e.setCurrency(trip.getCurrency());
        e.setOrganizerId(trip.getOrganizerId());
        e.setLatitude(trip.getLatitude());
        e.setLongitude(trip.getLongitude());
        e.setVersion(trip.getVersion());
        PaymentTerms t = trip.getPaymentTerms();
        e.setPaymentTerms(new PaymentTermsEmbeddable(
                t.depositAmount(), t.depositPercent(), t.depositDueDate(),
                t.balanceAmount(), t.balanceDueDate()));
        return e;
    }
}
