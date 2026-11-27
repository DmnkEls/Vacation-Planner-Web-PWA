package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import jakarta.validation.constraints.NotNull;

public record ChangeOptionStatusRequest(@NotNull(message = "Der Status fehlt.") OptionStatus status) {
}
