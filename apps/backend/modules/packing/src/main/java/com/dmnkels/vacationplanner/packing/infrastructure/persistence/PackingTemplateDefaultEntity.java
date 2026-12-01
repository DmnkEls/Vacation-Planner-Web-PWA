package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Zeile in {@code packing.template_defaults} (#50): eine der Vorlagen, mit denen neue Reisen der Person starten. */
@Entity
@Table(name = "template_defaults", schema = "packing")
@IdClass(PackingTemplateDefaultEntity.Key.class)
public class PackingTemplateDefaultEntity {

    @Id
    private UUID userId;
    @Id
    private UUID templateId;
    private int position;

    public PackingTemplateDefaultEntity() {
    }

    public PackingTemplateDefaultEntity(UUID userId, UUID templateId, int position) {
        this.userId = userId;
        this.templateId = templateId;
        this.position = position;
    }

    public UUID getUserId() { return userId; }
    public UUID getTemplateId() { return templateId; }
    public int getPosition() { return position; }

    /** Schlüssel per JPA-Vorschrift: serialisierbar, öffentlicher Standardkonstruktor, equals/hashCode über beide Teile. */
    public static class Key implements Serializable {
        private UUID userId;
        private UUID templateId;

        public Key() {
        }

        public Key(UUID userId, UUID templateId) {
            this.userId = userId;
            this.templateId = templateId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other && Objects.equals(userId, other.userId) && Objects.equals(templateId, other.templateId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, templateId);
        }
    }
}
