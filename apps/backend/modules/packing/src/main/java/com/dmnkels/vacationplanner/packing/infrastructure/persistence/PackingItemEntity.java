package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "packing_items", schema = "packing")
public class PackingItemEntity {

    @Id
    private UUID id;
    private UUID tripId;
    private String text;
    private boolean checked;
    /** Reihenfolge innerhalb der Reise (#50); ältere Einträge stehen bei 0. */
    private int position;

    public PackingItemEntity() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean checked) { this.checked = checked; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
}
