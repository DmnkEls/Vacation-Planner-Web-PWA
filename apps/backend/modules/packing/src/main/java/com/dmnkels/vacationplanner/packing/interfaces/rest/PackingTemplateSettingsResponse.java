package com.dmnkels.vacationplanner.packing.interfaces.rest;

import java.util.List;
import java.util.UUID;

/** Welche Vorlagen eine neue Reise des Nutzers mitbringt, in dieser Folge (leer = keine). */
public record PackingTemplateSettingsResponse(List<UUID> defaultTemplateIds) {

    public static PackingTemplateSettingsResponse of(List<UUID> ids) {
        return new PackingTemplateSettingsResponse(List.copyOf(ids));
    }
}
