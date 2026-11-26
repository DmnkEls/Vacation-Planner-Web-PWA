package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record InviteRequest(@NotNull UUID userId, ParticipantRole role) {
}
