package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "participants", schema = "collaboration")
@IdClass(ParticipantId.class)
public class ParticipantEntity {

    @Id
    private UUID tripId;
    @Id
    private UUID userId;
    private String role;

    public ParticipantEntity() {
    }

    public ParticipantEntity(UUID tripId, UUID userId, String role) {
        this.tripId = tripId;
        this.userId = userId;
        this.role = role;
    }

    public UUID getTripId() { return tripId; }
    public void setTripId(UUID tripId) { this.tripId = tripId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ParticipantEntity that)) return false;
        return Objects.equals(tripId, that.tripId) && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripId, userId);
    }
}
