package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Teilen-Use-Cases: Teilnehmer einladen, Rollen ändern, entfernen, auflisten.
 * Der Owner wird beim Anlegen eines Trips synchron über den Port {@code TripAccess}
 * angelegt ({@link ParticipantTripAccess}), nicht mehr per Event (ADR-0008).
 * Wer was darf, prüft der Controller (ADR-0007).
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

    /** Lädt einen Nutzer ein (Standardrolle VIEWER). Die Rolle OWNER wird nie vergeben. */
    @Transactional
    public Participant invite(UUID tripId, UUID userId, ParticipantRole role) {
        ParticipantRole target = role == null ? ParticipantRole.VIEWER : role;
        if (target == ParticipantRole.OWNER) {
            throw new IllegalArgumentException("Die Rolle OWNER kann nicht vergeben werden.");
        }
        var existing = participants.findByTripIdAndUserId(tripId, userId);
        if (existing.isPresent() && existing.get().role() == ParticipantRole.OWNER) {
            throw new IllegalStateException("Der Owner ist bereits Teilnehmer und kann nicht herabgestuft werden.");
        }
        return participants.save(new Participant(tripId, userId, target));
    }

    @Transactional
    public Participant changeRole(UUID tripId, UUID userId, ParticipantRole role) {
        Participant existing = participants.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ParticipantNotFoundException(tripId, userId));
        if (existing.role() == ParticipantRole.OWNER) {
            throw new IllegalStateException("Die Owner-Rolle kann nicht geändert werden.");
        }
        if (role == null || role == ParticipantRole.OWNER) {
            throw new IllegalArgumentException("Erlaubte Rollen: EDITOR oder VIEWER.");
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

    /** Räumt alle Teilnehmer eines gelöschten Trips auf. */
    @Transactional
    public void removeAllOf(UUID tripId) {
        participants.deleteByTripId(tripId);
    }

    @Transactional(readOnly = true)
    public List<Participant> list(UUID tripId) {
        return participants.findByTripId(tripId);
    }
}
