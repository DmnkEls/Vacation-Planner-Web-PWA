package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** Die IDs aller Unterkunfts-Optionen einer Reise, in der gewünschten Reihenfolge (#20). */
public record AccommodationOrderRequest(
        @NotEmpty(message = "Die Reihenfolge braucht die IDs aller Unterkünfte der Reise.")
        List<@NotNull(message = "Jede Position braucht die ID einer Unterkunft.") UUID> optionIds) {
}
