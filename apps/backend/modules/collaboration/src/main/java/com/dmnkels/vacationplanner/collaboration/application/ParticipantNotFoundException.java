package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class ParticipantNotFoundException extends NotFoundException {

    public ParticipantNotFoundException(UUID tripId, UUID userId) {
        super("Teilnehmer nicht gefunden: trip=" + tripId + " user=" + userId);
    }
}
