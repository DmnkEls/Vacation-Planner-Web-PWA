package com.dmnkels.vacationplanner.accommodation.infrastructure.persistence;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccommodationOptionRepositoryImpl implements AccommodationOptionRepository {

    private final AccommodationOptionJpaRepository jpa;

    public AccommodationOptionRepositoryImpl(AccommodationOptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public AccommodationOption save(AccommodationOption o) {
        AccommodationOptionEntity e = jpa.findById(o.id()).orElseGet(AccommodationOptionEntity::new);
        e.setId(o.id());
        e.setTripId(o.tripId());
        e.setName(o.name());
        e.setPlaceName(o.placeName());
        e.setLatitude(o.latitude());
        e.setLongitude(o.longitude());
        e.setLink(o.link());
        OptionPrice price = o.price();
        e.setAmount(price == null ? null : price.amount());
        e.setPriceUnit(price == null ? null : price.unit());
        e.setNights(price == null ? null : price.nights());
        e.setCurrency(price == null ? null : price.currency());
        e.setExchangeRate(price == null ? null : price.exchangeRate());
        e.setFreeCancellationUntil(o.freeCancellationUntil());
        e.setCancellationTerms(o.cancellationTerms());
        e.setBoard(o.board());
        e.setNotes(o.notes());
        e.setStatus(o.status());
        e.setCreatedAt(o.createdAt());
        return toDomain(jpa.save(e));
    }

    @Override
    public Optional<AccommodationOption> findById(UUID id) {
        return jpa.findById(id).map(AccommodationOptionRepositoryImpl::toDomain);
    }

    @Override
    public List<AccommodationOption> findByTripId(UUID tripId) {
        return jpa.findByTripIdOrderByCreatedAtAscIdAsc(tripId).stream()
                .map(AccommodationOptionRepositoryImpl::toDomain).toList();
    }

    @Override
    public long countByTripId(UUID tripId) {
        return jpa.countByTripId(tripId);
    }

    @Override
    public long countBookedByTripId(UUID tripId) {
        return jpa.countByTripIdAndStatus(tripId, OptionStatus.BOOKED);
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private static AccommodationOption toDomain(AccommodationOptionEntity e) {
        OptionPrice price = e.getAmount() == null && e.getCurrency() == null
                ? new OptionPrice(null, e.getPriceUnit(), e.getNights(), null, null)
                : new OptionPrice(e.getAmount(), e.getPriceUnit(), e.getNights(), e.getCurrency(), e.getExchangeRate());
        return new AccommodationOption(e.getId(), e.getTripId(), e.getName(), e.getPlaceName(), e.getLatitude(),
                e.getLongitude(), e.getLink(), price, e.getFreeCancellationUntil(), e.getCancellationTerms(),
                e.getBoard(), e.getNotes(), e.getStatus(), e.getCreatedAt());
    }
}
