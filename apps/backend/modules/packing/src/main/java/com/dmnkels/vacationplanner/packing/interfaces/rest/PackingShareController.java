package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.packing.application.PackingShareService;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLink;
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

/** Links zum Teilen der Packliste (#211). Anlegen, Auflisten und Widerrufen nur für den Organisator (OWNER). */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/packing/share-links")
public class PackingShareController {

    private final PackingShareService shares;
    private final TripAccess access;

    public PackingShareController(PackingShareService shares, TripAccess access) {
        this.shares = shares;
        this.access = access;
    }

    /** Liefert den Klartext-Token genau einmal; danach ist nur noch die Id sichtbar. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedShareLinkResponse create(@PathVariable UUID tripId,
                                           @RequestBody(required = false) CreateShareLinkRequest body,
                                           Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireOwner(tripId, userId);
        PackingShareService.CreatedLink created = shares.create(tripId, userId, body == null ? null : body.token());
        return new CreatedShareLinkResponse(created.link().id(), created.token(), created.link().createdAt());
    }

    @GetMapping
    public List<ShareLinkResponse> list(@PathVariable UUID tripId, Principal principal) {
        access.requireOwner(tripId, CurrentUser.id(principal));
        return shares.listActive(tripId).stream().map(ShareLinkResponse::of).toList();
    }

    @DeleteMapping("/{linkId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID tripId, @PathVariable UUID linkId, Principal principal) {
        access.requireOwner(tripId, CurrentUser.id(principal));
        shares.revoke(tripId, linkId);
    }

    public record ShareLinkResponse(UUID id, Instant createdAt) {
        static ShareLinkResponse of(PackingShareLink link) {
            return new ShareLinkResponse(link.id(), link.createdAt());
        }
    }

    public record CreatedShareLinkResponse(UUID id, String token, Instant createdAt) {
    }

    /** Optional: ein vom Gerät erzeugter Token (Link auch offline anlegbar). Ohne Angabe erzeugt der Server einen. */
    public record CreateShareLinkRequest(String token) {
    }
}
