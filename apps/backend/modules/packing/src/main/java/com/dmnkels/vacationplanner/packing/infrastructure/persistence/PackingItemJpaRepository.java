package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PackingItemJpaRepository extends JpaRepository<PackingItemEntity, UUID> {

    /** Gespeicherte Reihenfolge (#50): ältere Einträge (Position 0) behalten ihre Folge nach ID, neue folgen. */
    @Query("select i from PackingItemEntity i where i.tripId = :tripId order by i.position asc, i.id asc")
    List<PackingItemEntity> findByTripId(@Param("tripId") UUID tripId);

    void deleteByTripId(UUID tripId);
}
