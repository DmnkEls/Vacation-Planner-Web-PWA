package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Neue Vorlage – auch beim Ableiten aus einer Packliste. */
public record PackingTemplateCreateRequest(@NotBlank @Size(max = PackingTemplate.MAX_NAME_LENGTH) String name) {
}
