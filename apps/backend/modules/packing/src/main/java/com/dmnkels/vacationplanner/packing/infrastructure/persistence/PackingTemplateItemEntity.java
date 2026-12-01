package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Zeile in {@code packing.template_items} (#50): Eintrag einer Vorlage mit seiner Stelle in der Reihenfolge. */
@Entity
@Table(name = "template_items", schema = "packing")
public class PackingTemplateItemEntity {

    @Id
    private UUID id;
    private UUID templateId;
    private String text;
    private int position;

    public PackingTemplateItemEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTemplateId() { return templateId; }
    public void setTemplateId(UUID templateId) { this.templateId = templateId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
}
