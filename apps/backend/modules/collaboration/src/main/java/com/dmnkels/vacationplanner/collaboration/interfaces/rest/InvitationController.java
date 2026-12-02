package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.InvitationService;
import com.dmnkels.vacationplanner.collaboration.application.ProfileService;
import com.dmnkels.vacationplanner.collaboration.domain.Invitation;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Einladungslinks: erzeugen, auflisten, zurückziehen = OWNER; einlösen = jeder angemeldete Nutzer mit gültigem Link. */
@RestController
@RequestMapping("/api/v1")
public class InvitationController {

    private final InvitationService service;
    private final ProfileService profiles;
    private final TripAccess access;

    public InvitationController(InvitationService service, ProfileService profiles, TripAccess access) {
        this.service = service;
        this.profiles = profiles;
        this.access = access;
    }

    public record CreateInvitationRequest(@NotNull ParticipantRole role) {
    }

    public record InvitationResponse(String token, ParticipantRole role, Instant expiresAt) {
    }

    public record AcceptResponse(UUID tripId) {
    }

    @PostMapping("/trips/{tripId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse create(@PathVariable UUID tripId, @RequestBody @Valid CreateInvitationRequest req,
                                     Principal principal) {
        UUID caller = CurrentUser.id(principal);
        access.requireOwner(tripId, caller);
        Invitation i = service.create(tripId, req.role(), caller);
        return new InvitationResponse(i.token(), i.role(), i.expiresAt());
    }

    /** Noch gültige Links der Reise – nur für den Organisator (#79). */
    @GetMapping("/trips/{tripId}/invitations")
    public List<InvitationResponse> listInvitations(@PathVariable UUID tripId, Principal principal) {
        access.requireOwner(tripId, CurrentUser.id(principal));
        return service.active(tripId).stream()
                .map(i -> new InvitationResponse(i.token(), i.role(), i.expiresAt()))
                .toList();
    }

    /** Zieht einen Link zurück (#79). */
    @DeleteMapping("/trips/{tripId}/invitations/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(@PathVariable UUID tripId, @PathVariable String token, Principal principal) {
        access.requireOwner(tripId, CurrentUser.id(principal));
        service.revoke(tripId, token);
    }

    @PostMapping("/invitations/{token}/accept")
    public AcceptResponse accept(@PathVariable String token, Principal principal) {
        UUID user = CurrentUser.id(principal);
        profiles.touch(user,
                TokenClaims.claim(principal, "name"),
                TokenClaims.claim(principal, "preferred_username"),
                TokenClaims.claim(principal, "email"));
        return new AcceptResponse(service.accept(token, user));
    }
}
