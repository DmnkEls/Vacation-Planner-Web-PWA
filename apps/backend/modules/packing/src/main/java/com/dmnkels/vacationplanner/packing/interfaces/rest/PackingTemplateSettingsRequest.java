package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Ersetzt die Standard-Vorlagen; jeder Eintrag muss eine eigene Vorlage sein (sonst 404), Doppelte fallen weg. */
public record PackingTemplateSettingsRequest(
        @NotNull @Size(max = PackingTemplate.MAX_TEMPLATES) List<@NotNull UUID> defaultTemplateIds) {
}
