package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParticipantServiceTest {

    @Mock
    ParticipantRepository participants;

    @InjectMocks
    ParticipantService service;

    @Test
    void addOwnerPersistsOwnerRole() {
        when(participants.save(any())).thenAnswer(inv -> inv.getArgument(0));
        UUID tripId = UUID.randomUUID();
        UUID user = UUID.randomUUID();

        Participant p = service.addOwner(tripId, user);

        assertThat(p.role()).isEqualTo(ParticipantRole.OWNER);
        verify(participants).save(any());
    }

    @Test
    void inviteDefaultsToViewer() {
        when(participants.findByTripIdAndUserId(any(), any())).thenReturn(Optional.empty());
        when(participants.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Participant p = service.invite(UUID.randomUUID(), UUID.randomUUID(), null);

        assertThat(p.role()).isEqualTo(ParticipantRole.VIEWER);
    }

    @Test
    void inviteNeverGrantsOwner() {
        assertThatThrownBy(() -> service.invite(UUID.randomUUID(), UUID.randomUUID(), ParticipantRole.OWNER))
                .isInstanceOf(IllegalArgumentException.class);
        verify(participants, never()).save(any());
    }

    @Test
    void inviteDoesNotDowngradeOwner() {
        UUID tripId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        when(participants.findByTripIdAndUserId(tripId, owner))
                .thenReturn(Optional.of(Participant.ownerOf(tripId, owner)));

        assertThatThrownBy(() -> service.invite(tripId, owner, ParticipantRole.VIEWER))
                .isInstanceOf(IllegalStateException.class);
        verify(participants, never()).save(any());
    }

    @Test
    void changeRoleRejectsOwner() {
        UUID tripId = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        when(participants.findByTripIdAndUserId(tripId, user))
                .thenReturn(Optional.of(Participant.ownerOf(tripId, user)));

        assertThatThrownBy(() -> service.changeRole(tripId, user, ParticipantRole.VIEWER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void changeRoleToOwnerIsRejected() {
        UUID tripId = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        when(participants.findByTripIdAndUserId(tripId, user))
                .thenReturn(Optional.of(new Participant(tripId, user, ParticipantRole.VIEWER)));

        assertThatThrownBy(() -> service.changeRole(tripId, user, ParticipantRole.OWNER))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void removeRejectsOwner() {
        UUID tripId = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        when(participants.findByTripIdAndUserId(tripId, user))
                .thenReturn(Optional.of(Participant.ownerOf(tripId, user)));

        assertThatThrownBy(() -> service.remove(tripId, user)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void removeAllOfDeletesByTrip() {
        UUID tripId = UUID.randomUUID();

        service.removeAllOf(tripId);

        verify(participants).deleteByTripId(tripId);
    }
}
