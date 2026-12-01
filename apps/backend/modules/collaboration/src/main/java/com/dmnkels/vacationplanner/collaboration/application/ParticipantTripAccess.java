package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Adapter für den Port {@link TripAccess}: die Teilnehmerliste ist die einzige Quelle der
 * Wahrheit dafür, wer einen Trip sehen oder ändern darf (ADR-0007).
 */
@Component
public class ParticipantTripAccess implements TripAccess {

    private final ParticipantRepository participants;

    public ParticipantTripAccess(ParticipantRepository participants) {
        this.participants = participants;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TripRole> roleOf(UUID tripId, UUID userId) {
        return participants.findByTripIdAndUserId(tripId, userId)
                .map(Participant::role)
                .map(ParticipantTripAccess::toTripRole);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> tripIdsOf(UUID userId) {
        return participants.findByUserId(userId).stream()
                .map(Participant::tripId)
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> participantIdsOf(UUID tripId) {
        return participants.findByTripId(tripId).stream().map(Participant::userId).toList();
    }

    @Override
    @Transactional
    public void grantOwner(UUID tripId, UUID userId) {
        participants.save(Participant.ownerOf(tripId, userId));
    }

    private static TripRole toTripRole(ParticipantRole role) {
        return switch (role) {
            case OWNER -> TripRole.OWNER;
            case EDITOR -> TripRole.EDITOR;
            case VIEWER -> TripRole.VIEWER;
        };
    }
}
