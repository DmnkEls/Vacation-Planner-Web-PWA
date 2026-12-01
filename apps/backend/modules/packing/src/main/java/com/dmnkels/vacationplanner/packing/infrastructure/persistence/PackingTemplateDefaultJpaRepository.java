package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface PackingTemplateDefaultJpaRepository
        extends JpaRepository<PackingTemplateDefaultEntity, PackingTemplateDefaultEntity.Key> {

    List<PackingTemplateDefaultEntity> findByUserIdOrderByPositionAsc(UUID userId);

    /** Siehe {@link PackingTemplateItemJpaRepository#deleteByTemplateId}: Ersetzen = sofort löschen, dann einfügen. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PackingTemplateDefaultEntity d where d.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
