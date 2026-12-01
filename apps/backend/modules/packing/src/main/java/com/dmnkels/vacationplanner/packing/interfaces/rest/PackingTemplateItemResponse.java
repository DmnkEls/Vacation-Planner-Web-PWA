package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplateItem;

import java.util.UUID;

/** Eintrag einer Vorlage; {@code position} ist seine Stelle in der Reihenfolge (0, 1, 2 …). */
public record PackingTemplateItemResponse(UUID id, String text, int position) {

    public static PackingTemplateItemResponse of(PackingTemplateItem item) {
        return new PackingTemplateItemResponse(item.id(), item.text(), item.position());
    }
}
