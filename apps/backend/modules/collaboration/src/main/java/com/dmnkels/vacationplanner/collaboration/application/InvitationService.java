package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Invitation;
import com.dmnkels.vacationplanner.collaboration.domain.InvitationRepository;
import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.error.GoneException;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/** Einladungslinks: Owner erzeugt, Eingeladene lösen ein. Abgelaufene Links liefern 410. */
@Service
public class InvitationService {

    static final Duration VALIDITY = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final InvitationRepository invitations;
    private final ParticipantRepository participants;

    public InvitationService(InvitationRepository invitations, ParticipantRepository participants) {
        this.invitations = invitations;
        this.participants = participants;
    }

    @Transactional
    public Invitation create(UUID tripId, ParticipantRole role, UUID createdBy) {
        if (role == null || role == ParticipantRole.OWNER) {
            throw new IllegalArgumentException("Erlaubte Rollen für Einladungen: EDITOR oder VIEWER.");
        }
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Invitation invitation = new Invitation(token, tripId, role, createdBy, Instant.now().plus(VALIDITY));
        invitations.save(invitation);
        return invitation;
    }

    /** Löst den Link ein und liefert die Trip-ID. Wer schon Teilnehmer ist, behält seine Rolle. */
    @Transactional
    public UUID accept(String token, UUID userId) {
        Invitation invitation = invitations.findByToken(token)
                .orElseThrow(() -> new NotFoundException("Einladung nicht gefunden."));
        if (invitation.isExpired(Instant.now())) {
            throw new GoneException("Die Einladung ist abgelaufen.");
        }
        if (!participants.existsByTripIdAndUserId(invitation.tripId(), userId)) {
            participants.save(new Participant(invitation.tripId(), userId, invitation.role()));
        }
        return invitation.tripId();
    }

    @Transactional
    public void removeAllOf(UUID tripId) {
        invitations.deleteByTripId(tripId);
    }
}
