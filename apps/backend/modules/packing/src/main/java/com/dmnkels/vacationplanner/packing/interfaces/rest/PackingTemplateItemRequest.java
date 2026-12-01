package com.dmnkels.vacationplanner.packing.interfaces.rest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Eintrag einer Vorlage ergänzen oder umbenennen. */
public record PackingTemplateItemRequest(@NotBlank @Size(max = 255) String text) {
}
