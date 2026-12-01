package com.dmnkels.vacationplanner.packing.domain;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

/** Ein Eintrag, der nicht zu der (eigenen) Vorlage gehört – wie ein fremder Eintrag „nicht vorhanden“ (ADR-0007). */
public class PackingTemplateItemNotFoundException extends NotFoundException {

    public PackingTemplateItemNotFoundException(UUID itemId) {
        super("Vorlagen-Eintrag nicht gefunden: " + itemId);
    }
}
