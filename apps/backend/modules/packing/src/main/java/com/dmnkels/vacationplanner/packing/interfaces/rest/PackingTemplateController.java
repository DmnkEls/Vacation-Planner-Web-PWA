package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.packing.application.PackingTemplateService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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
import java.util.UUID;

/**
 * Packlisten-Vorlagen (#50, ADR-0026): privat je Nutzer; jede Änderung nennt den Nutzer, eine Vorlage
 * jemand anderes gilt als nicht vorhanden. Das Anhängen an eine Reise liegt beim Trip
 * ({@link PackingController}), weil es dessen Rechte braucht.
 */
@RestController
@RequestMapping("/api/v1/packing/templates")
public class PackingTemplateController {

    private final PackingTemplateService service;

    public PackingTemplateController(PackingTemplateService service) {
        this.service = service;
    }

    @GetMapping
    public List<PackingTemplateResponse> listPackingTemplates(Principal principal) {
        return service.list(CurrentUser.id(principal)).stream().map(PackingTemplateResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PackingTemplateResponse createPackingTemplate(@RequestBody @Valid PackingTemplateCreateRequest req, Principal principal) {
        return PackingTemplateResponse.of(service.create(CurrentUser.id(principal), req.name()));
    }

    @PutMapping("/{id}")
    public PackingTemplateResponse renamePackingTemplate(@PathVariable UUID id, @RequestBody @Valid PackingTemplateRenameRequest req,
                                          Principal principal) {
        return PackingTemplateResponse.of(service.rename(CurrentUser.id(principal), id, req.name()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePackingTemplate(@PathVariable UUID id, Principal principal) {
        service.delete(CurrentUser.id(principal), id);
    }

    @PostMapping("/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    public PackingTemplateItemResponse addItem(@PathVariable UUID id, @RequestBody @Valid PackingTemplateItemRequest req,
                                               Principal principal) {
        return PackingTemplateItemResponse.of(service.addItem(CurrentUser.id(principal), id, req.text()));
    }

    /** {@code /items/order} vor {@code /items/{itemId}}: das Literal gewinnt gegen die Variable. */
    @PutMapping("/{id}/items/order")
    public List<PackingTemplateItemResponse> reorder(@PathVariable UUID id,
                                                     @RequestBody @Valid PackingTemplateOrderRequest req,
                                                     Principal principal) {
        return service.reorder(CurrentUser.id(principal), id, req.itemIds()).stream()
                .map(PackingTemplateItemResponse::of).toList();
    }

    @PutMapping("/{id}/items/{itemId}")
    public PackingTemplateItemResponse renameItem(@PathVariable UUID id, @PathVariable UUID itemId,
                                                  @RequestBody @Valid PackingTemplateItemRequest req,
                                                  Principal principal) {
        return PackingTemplateItemResponse.of(service.renameItem(CurrentUser.id(principal), id, itemId, req.text()));
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@PathVariable UUID id, @PathVariable UUID itemId, Principal principal) {
        service.removeItem(CurrentUser.id(principal), id, itemId);
    }

    @GetMapping("/settings")
    public PackingTemplateSettingsResponse settings(Principal principal) {
        return PackingTemplateSettingsResponse.of(service.settings(CurrentUser.id(principal)));
    }

    @PutMapping("/settings")
    public PackingTemplateSettingsResponse savePackingTemplateSettings(@RequestBody @Valid PackingTemplateSettingsRequest req,
                                                        Principal principal) {
        return PackingTemplateSettingsResponse.of(service.saveSettings(CurrentUser.id(principal), req.defaultTemplateIds()));
    }
}
