package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Zeile in {@code packing.templates} (#50): eine Vorlage, gehört einer Person. */
@Entity
@Table(name = "templates", schema = "packing")
public class PackingTemplateEntity {

    @Id
    private UUID id;
    private UUID ownerId;
    private String name;

    public PackingTemplateEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
