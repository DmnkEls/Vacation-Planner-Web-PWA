package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface PackingTemplateJpaRepository extends JpaRepository<PackingTemplateEntity, UUID> {

    /** Alphabetisch nach Name; bei gleichem Namen entscheidet die ID, damit die Folge stabil ist. */
    @Query("select t from PackingTemplateEntity t where t.ownerId = :ownerId order by lower(t.name), t.id")
    List<PackingTemplateEntity> findAllByOwnerId(@Param("ownerId") UUID ownerId);

    long countByOwnerId(UUID ownerId);
}
