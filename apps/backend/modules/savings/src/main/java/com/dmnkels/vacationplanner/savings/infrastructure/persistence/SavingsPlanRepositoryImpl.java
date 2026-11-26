package com.dmnkels.vacationplanner.savings.infrastructure.persistence;

import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlanRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class SavingsPlanRepositoryImpl implements SavingsPlanRepository {

    private final SavingsPlanJpaRepository jpa;

    public SavingsPlanRepositoryImpl(SavingsPlanJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public SavingsPlan save(SavingsPlan plan) {
        return toDomain(jpa.save(toEntity(plan)));
    }

    @Override
    public Optional<SavingsPlan> findById(UUID id) {
        return jpa.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<SavingsPlan> findByTripIdAndUserId(UUID tripId, UUID userId) {
        return jpa.findByTripIdAndUserId(tripId, userId).map(this::toDomain);
    }

    @Override
    public List<SavingsPlan> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream().map(this::toDomain).toList();
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private SavingsPlan toDomain(SavingsPlanEntity e) {
        return SavingsPlan.rehydrate(e.getId(), e.getTripId(), e.getUserId(), e.getTargetAmount(),
                e.getDeadline(), e.getMonthlyRate(), e.getCurrency(), e.getSavedAmount());
    }

    private SavingsPlanEntity toEntity(SavingsPlan p) {
        SavingsPlanEntity e = new SavingsPlanEntity();
        e.setId(p.getId());
        e.setTripId(p.getTripId());
        e.setUserId(p.getUserId());
        e.setTargetAmount(p.getTargetAmount());
        e.setDeadline(p.getDeadline());
        e.setMonthlyRate(p.getMonthlyRate());
        e.setCurrency(p.getCurrency());
        e.setSavedAmount(p.getSavedAmount());
        return e;
    }
}
