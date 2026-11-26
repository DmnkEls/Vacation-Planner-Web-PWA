package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.error.ForbiddenOperationException;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.security.TripRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParticipantTripAccessTest {

    @Mock
    ParticipantRepository participants;

    @InjectMocks
    ParticipantTripAccess access;

    final UUID trip = UUID.randomUUID();
    final UUID user = UUID.randomUUID();

    @Test
    void strangerSeesNothingAs404() {
        when(participants.findByTripIdAndUserId(trip, user)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireView(trip, user)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void viewerMayReadButNotEdit() {
        when(participants.findByTripIdAndUserId(trip, user))
                .thenReturn(Optional.of(new Participant(trip, user, ParticipantRole.VIEWER)));

        assertThat(access.requireView(trip, user)).isEqualTo(TripRole.VIEWER);
        assertThatThrownBy(() -> access.requireEdit(trip, user)).isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void editorMayEditButNotOwnerActions() {
        when(participants.findByTripIdAndUserId(trip, user))
                .thenReturn(Optional.of(new Participant(trip, user, ParticipantRole.EDITOR)));

        assertThat(access.requireEdit(trip, user)).isEqualTo(TripRole.EDITOR);
        assertThatThrownBy(() -> access.requireOwner(trip, user)).isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void ownerMayDoEverything() {
        when(participants.findByTripIdAndUserId(trip, user))
                .thenReturn(Optional.of(Participant.ownerOf(trip, user)));

        assertThat(access.requireOwner(trip, user)).isEqualTo(TripRole.OWNER);
    }

    @Test
    void tripIdsOfListsTripsOfTheUser() {
        when(participants.findByUserId(user)).thenReturn(List.of(Participant.ownerOf(trip, user)));

        assertThat(access.tripIdsOf(user)).isEqualTo(Set.of(trip));
    }
}
