package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;

import java.util.List;
import java.util.UUID;

/** Packlisten-Vorlage (#50) mit ihren Einträgen in Reihenfolge. */
public record PackingTemplateResponse(UUID id, String name, List<PackingTemplateItemResponse> items) {

    public static PackingTemplateResponse of(PackingTemplate template) {
        return new PackingTemplateResponse(
                template.id(),
                template.name(),
                template.items().stream().map(PackingTemplateItemResponse::of).toList());
    }
}
