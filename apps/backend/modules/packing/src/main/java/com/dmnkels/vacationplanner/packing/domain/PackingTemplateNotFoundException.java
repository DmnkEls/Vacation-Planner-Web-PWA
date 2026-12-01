package com.dmnkels.vacationplanner.packing.domain;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

/** Eine Vorlage, die es nicht gibt oder jemand anderem gehört – beides „nicht vorhanden“ (kein Informationsleck). */
public class PackingTemplateNotFoundException extends NotFoundException {

    public PackingTemplateNotFoundException(UUID templateId) {
        super("Packlisten-Vorlage nicht gefunden: " + templateId);
    }
}
