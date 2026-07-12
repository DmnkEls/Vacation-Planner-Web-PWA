package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface PackingItemJpaRepository extends JpaRepository<PackingItemEntity, UUID> {

    List<PackingItemEntity> findByTripId(UUID tripId);

    @Modifying
    @Query("update PackingItemEntity p set p.checked = not p.checked where p.id = :id")
    void toggleChecked(UUID id);
}
