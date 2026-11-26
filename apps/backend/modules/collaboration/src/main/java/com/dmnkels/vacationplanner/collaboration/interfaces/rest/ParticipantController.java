package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.ParticipantService;
import com.dmnkels.vacationplanner.collaboration.application.ProfileService;
import com.dmnkels.vacationplanner.collaboration.domain.UserProfile;
import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.error.ForbiddenOperationException;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Teilnehmer eines Trips (ADR-0007): lesen = Teilnehmer; einladen = OWNER/EDITOR (EDITOR nur
 * als VIEWER); Rolle ändern = OWNER; entfernen = OWNER, oder man verlässt den Trip selbst.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/participants")
public class ParticipantController {

    private final ParticipantService service;
    private final TripAccess access;
    private final ProfileService profiles;

    public ParticipantController(ParticipantService service, TripAccess access, ProfileService profiles) {
        this.service = service;
        this.access = access;
        this.profiles = profiles;
    }

    @GetMapping
    public List<ParticipantResponse> list(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        List<Participant> list = service.list(tripId);
        Map<UUID, UserProfile> names = profiles.byIds(list.stream().map(Participant::userId).toList());
        return list.stream().map(p -> toResponse(p, names)).toList();
    }

    @PostMapping
    public ResponseEntity<ParticipantResponse> invite(@PathVariable UUID tripId,
                                                      @RequestBody @Valid InviteRequest req,
                                                      Principal principal) {
        TripRole caller = access.requireEdit(tripId, CurrentUser.id(principal));
        ParticipantRole role = req.role() == null ? ParticipantRole.VIEWER : req.role();
        if (caller != TripRole.OWNER && role != ParticipantRole.VIEWER) {
            throw new ForbiddenOperationException("Editoren dürfen nur Betrachter (VIEWER) einladen.");
        }
        Participant saved = service.invite(tripId, req.userId(), role);
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved, profiles.byIds(List.of(saved.userId()))));
    }

    @PutMapping("/{userId}")
    public ParticipantResponse changeRole(@PathVariable UUID tripId, @PathVariable UUID userId,
                                          @RequestBody @Valid ChangeRoleRequest req, Principal principal) {
        access.requireOwner(tripId, CurrentUser.id(principal));
        Participant changed = service.changeRole(tripId, userId, req.role());
        return toResponse(changed, profiles.byIds(List.of(userId)));
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tripId, @PathVariable UUID userId, Principal principal) {
        UUID caller = CurrentUser.id(principal);
        if (caller.equals(userId)) {
            access.requireView(tripId, caller); // sich selbst entfernen (Trip verlassen)
        } else {
            access.requireOwner(tripId, caller);
        }
        service.remove(tripId, userId);
    }

    private static ParticipantResponse toResponse(Participant p, Map<UUID, UserProfile> names) {
        UserProfile profile = names.get(p.userId());
        return new ParticipantResponse(p.tripId(), p.userId(), p.role(),
                profile != null ? profile.displayName() : null);
    }
}
