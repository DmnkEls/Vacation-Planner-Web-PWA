package com.dmnkels.vacationplanner.collaboration.domain;

import java.util.UUID;

public record Participant(UUID tripId, UUID userId, ParticipantRole role) {

    public static Participant ownerOf(UUID tripId, UUID userId) {
        return new Participant(tripId, userId, ParticipantRole.OWNER);
    }

    public Participant withRole(ParticipantRole newRole) {
        return new Participant(tripId, userId, newRole);
    }
}
