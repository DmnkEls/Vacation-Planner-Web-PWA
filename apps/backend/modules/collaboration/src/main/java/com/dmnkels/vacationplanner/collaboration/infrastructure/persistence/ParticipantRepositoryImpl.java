package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ParticipantRepositoryImpl implements ParticipantRepository {

    private final ParticipantJpaRepository jpa;

    public ParticipantRepositoryImpl(ParticipantJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Participant save(Participant p) {
        return toDomain(jpa.save(toEntity(p)));
    }

    @Override
    public Optional<Participant> findByTripIdAndUserId(UUID tripId, UUID userId) {
        return jpa.findByTripIdAndUserId(tripId, userId).map(this::toDomain);
    }

    @Override
    public List<Participant> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Participant> findByUserId(UUID userId) {
        return jpa.findByUserId(userId).stream().map(this::toDomain).toList();
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    @Override
    public void deleteByTripIdAndUserId(UUID tripId, UUID userId) {
        jpa.deleteByTripIdAndUserId(tripId, userId);
    }

    @Override
    public boolean existsByTripIdAndUserId(UUID tripId, UUID userId) {
        return jpa.existsByTripIdAndUserId(tripId, userId);
    }

    private Participant toDomain(ParticipantEntity e) {
        return new Participant(e.getTripId(), e.getUserId(), ParticipantRole.valueOf(e.getRole()));
    }

    private ParticipantEntity toEntity(Participant p) {
        return new ParticipantEntity(p.tripId(), p.userId(), p.role().name());
    }
}
