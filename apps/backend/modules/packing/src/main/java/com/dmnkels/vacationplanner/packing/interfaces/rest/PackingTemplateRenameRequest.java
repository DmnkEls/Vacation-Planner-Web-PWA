package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Vorlage umbenennen. */
public record PackingTemplateRenameRequest(@NotBlank @Size(max = PackingTemplate.MAX_NAME_LENGTH) String name) {
}
