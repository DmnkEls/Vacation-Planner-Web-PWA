package com.dmnkels.vacationplanner.collaboration.domain;

import java.time.Instant;
import java.util.UUID;

/** Einladungslink: wer ihn (angemeldet) öffnet, tritt dem Trip mit der Rolle bei, bis er abläuft. */
public record Invitation(String token, UUID tripId, ParticipantRole role, UUID createdBy, Instant expiresAt) {

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
