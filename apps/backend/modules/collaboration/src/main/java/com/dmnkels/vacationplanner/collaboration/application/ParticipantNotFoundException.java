package com.dmnkels.vacationplanner.collaboration.application;

import java.util.UUID;

public class ParticipantNotFoundException extends RuntimeException {
    public ParticipantNotFoundException(UUID tripId, UUID userId) {
        super("Teilnehmer nicht gefunden: trip=" + tripId + " user=" + userId);
    }
}
