package com.dmnkels.vacationplanner.integrations.restaurants.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface OverpassCacheJpaRepository extends JpaRepository<OverpassCacheEntity, String> {

    @Modifying
    @Query("delete from OverpassCacheEntity c where c.fetchedAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
