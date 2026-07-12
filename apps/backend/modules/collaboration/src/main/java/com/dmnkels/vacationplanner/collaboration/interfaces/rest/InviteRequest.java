package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;

import java.util.UUID;

public record InviteRequest(UUID userId, ParticipantRole role) {
}
