package com.dmnkels.vacationplanner.budget.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Anteil eines Teilnehmers an einer Kostenposition (#27); fällt mit der Position weg (ON DELETE CASCADE). */
@Entity
@Table(name = "cost_item_shares", schema = "budget")
@IdClass(CostItemShareEntity.Key.class)
public class CostItemShareEntity {
    @Id
    private UUID costItemId;
    @Id
    private UUID userId;
    private int weight;

    public CostItemShareEntity() {
    }

    public CostItemShareEntity(UUID costItemId, UUID userId, int weight) {
        this.costItemId = costItemId;
        this.userId = userId;
        this.weight = weight;
    }

    public UUID getCostItemId() { return costItemId; }
    public UUID getUserId() { return userId; }
    public int getWeight() { return weight; }

    static class Key implements Serializable {
        private UUID costItemId;
        private UUID userId;

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other && Objects.equals(costItemId, other.costItemId) && Objects.equals(userId, other.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(costItemId, userId);
        }
    }
}
