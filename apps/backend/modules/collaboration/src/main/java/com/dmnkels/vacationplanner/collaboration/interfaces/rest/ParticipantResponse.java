package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;

import java.util.UUID;

/** displayName ist null, solange der Nutzer sich noch nie angemeldet hat. */
public record ParticipantResponse(UUID tripId, UUID userId, ParticipantRole role, String displayName) {
}
