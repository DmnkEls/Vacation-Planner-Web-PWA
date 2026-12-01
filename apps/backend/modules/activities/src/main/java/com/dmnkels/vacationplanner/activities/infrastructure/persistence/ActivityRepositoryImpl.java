package com.dmnkels.vacationplanner.activities.infrastructure.persistence;

import com.dmnkels.vacationplanner.activities.domain.Activity;
import com.dmnkels.vacationplanner.activities.domain.ActivityCost;
import com.dmnkels.vacationplanner.activities.domain.ActivityRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ActivityRepositoryImpl implements ActivityRepository {

    private final ActivityJpaRepository jpa;

    public ActivityRepositoryImpl(ActivityJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Activity save(Activity a) {
        ActivityEntity e = jpa.findById(a.id()).orElseGet(ActivityEntity::new);
        e.setId(a.id());
        e.setTripId(a.tripId());
        e.setActivityDate(a.date());
        e.setStartTime(a.startTime());
        e.setTitle(a.title());
        e.setCategory(a.category());
        e.setPlaceName(a.placeName());
        e.setLatitude(a.latitude());
        e.setLongitude(a.longitude());
        ActivityCost cost = a.cost();
        e.setAmount(cost == null ? null : cost.amount());
        e.setCurrency(cost == null ? null : cost.currency());
        e.setExchangeRate(cost == null ? null : cost.exchangeRate());
        e.setBookingStatus(a.bookingStatus());
        e.setLink(a.link());
        e.setNotes(a.notes());
        e.setPosition(a.position());
        e.setCreatedAt(a.createdAt());
        return toDomain(jpa.save(e));
    }

    @Override
    public Optional<Activity> findById(UUID id) {
        return jpa.findById(id).map(ActivityRepositoryImpl::toDomain);
    }

    @Override
    public List<Activity> findByTripId(UUID tripId) {
        return jpa.findByTripIdOrderByActivityDateAscStartTimeAscPositionAscIdAsc(tripId).stream()
                .map(ActivityRepositoryImpl::toDomain).toList();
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

    private static Activity toDomain(ActivityEntity e) {
        ActivityCost cost = e.getAmount() == null ? null
                : new ActivityCost(e.getAmount(), e.getCurrency(), e.getExchangeRate());
        return new Activity(e.getId(), e.getTripId(), e.getActivityDate(), e.getStartTime(), e.getTitle(),
                e.getCategory(), e.getPlaceName(), e.getLatitude(), e.getLongitude(), cost,
                e.getBookingStatus(), e.getLink(), e.getNotes(), e.getPosition() == null ? 0 : e.getPosition(),
                e.getCreatedAt());
    }
}
