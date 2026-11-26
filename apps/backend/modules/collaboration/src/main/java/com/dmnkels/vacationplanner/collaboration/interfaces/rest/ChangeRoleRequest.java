package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import jakarta.validation.constraints.NotNull;

public record ChangeRoleRequest(@NotNull ParticipantRole role) {
}
