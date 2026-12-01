package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.packing.application.PackingService;
import com.dmnkels.vacationplanner.packing.application.PackingTemplateService;
import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
import java.util.List;
import java.util.UUID;

/** Packliste (ADR-0007): lesen = Teilnehmer; hinzufügen, abhaken, löschen = OWNER/EDITOR.
 * Vorlagen (#50, ADR-0026) anhängen oder aus der Packliste ableiten = OWNER/EDITOR. */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/packing")
public class PackingController {

    private final PackingService service;
    private final PackingTemplateService templates;
    private final TripAccess access;

    public PackingController(PackingService service, PackingTemplateService templates, TripAccess access) {
        this.service = service;
        this.templates = templates;
        this.access = access;
    }

    @GetMapping
    public List<PackingItemResponse> list(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return service.list(tripId).stream().map(PackingController::toResponse).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PackingItemResponse add(@PathVariable UUID tripId, @RequestBody @Valid AddItemRequest req,
                                   Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return toResponse(service.add(tripId, req.text()));
    }

    /** Hängt eine eigene Vorlage an die Packliste: Kopien in Vorlagen-Reihenfolge, ohne Doppelte. Liefert die neu angelegten Einträge. */
    @PostMapping("/templates/{templateId}")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PackingItemResponse> attachTemplate(@PathVariable UUID tripId, @PathVariable UUID templateId,
                                                    Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireEdit(tripId, userId);
        return templates.attach(userId, tripId, templateId).stream().map(PackingController::toResponse).toList();
    }

    /** Macht aus der Packliste der Reise eine neue Vorlage des Nutzers. */
    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    public PackingTemplateResponse deriveTemplate(@PathVariable UUID tripId,
                                                  @RequestBody @Valid PackingTemplateCreateRequest req,
                                                  Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireEdit(tripId, userId);
        return PackingTemplateResponse.of(templates.derive(userId, tripId, req.name()));
    }

    @PostMapping("/{itemId}/toggle")
    public PackingItemResponse toggle(@PathVariable UUID tripId, @PathVariable UUID itemId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return toResponse(service.toggle(tripId, itemId));
    }

    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tripId, @PathVariable UUID itemId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, itemId);
    }

    private static PackingItemResponse toResponse(PackingItem i) {
        return new PackingItemResponse(i.id(), i.tripId(), i.text(), i.checked(), i.position());
    }

    public record AddItemRequest(@NotBlank @Size(max = 255) String text) {
    }
}
