package com.dmnkels.vacationplanner.packing.domain;

import java.time.Instant;
import java.util.UUID;

/** Ein Link, über den Angemeldete die Packliste einer Reise bearbeiten können (#211). Ohne Token-Klartext. */
public record PackingShareLink(UUID id, UUID tripId, UUID createdBy, Instant createdAt) {
}
