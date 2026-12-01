package com.dmnkels.vacationplanner.packing.domain;

import java.util.UUID;

/** Eintrag einer Vorlage: Text und Stelle in der Reihenfolge (0 = zuerst). */
public record PackingTemplateItem(UUID id, String text, int position) {

    public PackingTemplateItem withText(String text) {
        return new PackingTemplateItem(id, text, position);
    }

    public PackingTemplateItem atPosition(int position) {
        return new PackingTemplateItem(id, text, position);
    }
}
