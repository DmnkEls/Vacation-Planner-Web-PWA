package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Die Eintrag-IDs der Vorlage in der gewünschten Reihenfolge – jeden genau einmal. */
public record PackingTemplateOrderRequest(@NotNull @Size(max = PackingTemplate.MAX_ITEMS) List<@NotNull UUID> itemIds) {
}
