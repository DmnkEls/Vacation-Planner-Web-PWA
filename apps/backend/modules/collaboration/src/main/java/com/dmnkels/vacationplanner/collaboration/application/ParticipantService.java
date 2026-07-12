package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Teilen-Use-Cases. Owner wird i.d.R. automatisch via TripCreated-Event angelegt
 * ({@link com.dmnkels.vacationplanner.collaboration.interfaces.CollaborationNatsSubscriber});
 * hier: weitere Teilnehmer einladen, Rollen ändern, entfernen, auflisten.
 */
@Service
public class ParticipantService {

    private final ParticipantRepository participants;

    public ParticipantService(ParticipantRepository participants) {
        this.participants = participants;
    }

    @Transactional
    public Participant addOwner(UUID tripId, UUID userId) {
        return participants.save(Participant.ownerOf(tripId, userId));
    }

    @Transactional
    public Participant invite(UUID tripId, UUID userId, ParticipantRole role) {
        return participants.save(new Participant(tripId, userId, role == null ? ParticipantRole.VIEWER : role));
    }

    @Transactional
    public Participant changeRole(UUID tripId, UUID userId, ParticipantRole role) {
        Participant existing = participants.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ParticipantNotFoundException(tripId, userId));
        if (existing.role() == ParticipantRole.OWNER) {
            throw new IllegalStateException("Die Owner-Rolle kann nicht geändert werden.");
        }
        return participants.save(existing.withRole(role));
    }

    @Transactional
    public void remove(UUID tripId, UUID userId) {
        Participant existing = participants.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ParticipantNotFoundException(tripId, userId));
        if (existing.role() == ParticipantRole.OWNER) {
            throw new IllegalStateException("Der Owner kann nicht entfernt werden.");
        }
        participants.deleteByTripIdAndUserId(tripId, userId);
    }

    @Transactional(readOnly = true)
    public List<Participant> list(UUID tripId) {
        return participants.findByTripId(tripId);
    }
}
