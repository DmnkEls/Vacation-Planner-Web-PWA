package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.common.events.EventEnvelope;
import com.dmnkels.vacationplanner.common.events.EventHandler;
import org.springframework.stereotype.Component;

/** Entfernt alle Teilnehmer, wenn ein Trip gelöscht wurde (idempotent). */
@Component("collaborationTripDeletedHandler")
public class TripDeletedHandler implements EventHandler {

    private final ParticipantService participants;
    private final InvitationService invitations;

    public TripDeletedHandler(ParticipantService participants, InvitationService invitations) {
        this.participants = participants;
        this.invitations = invitations;
    }

    @Override
    public String consumerName() {
        return "collaboration.trip-deleted";
    }

    @Override
    public String eventType() {
        return "TripDeleted";
    }

    @Override
    public void handle(EventEnvelope event) {
        participants.removeAllOf(event.aggregateId());
        invitations.removeAllOf(event.aggregateId());
    }
}
