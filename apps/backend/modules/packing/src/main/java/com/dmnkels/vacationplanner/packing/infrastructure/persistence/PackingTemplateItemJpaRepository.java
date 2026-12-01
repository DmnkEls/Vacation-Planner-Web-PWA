package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface PackingTemplateItemJpaRepository extends JpaRepository<PackingTemplateItemEntity, UUID> {

    List<PackingTemplateItemEntity> findByTemplateIdInOrderByPositionAsc(Collection<UUID> templateIds);

    /**
     * Löscht direkt in der Tabelle statt erst zu laden: Hibernate führt Einfügungen vor Löschungen aus, beim
     * Ersetzen der Einträge (gleiche IDs) käme es sonst zum Schlüsselkonflikt. Der Persistenzkontext wird
     * geleert, damit die danach gespeicherten Einträge wirklich eingefügt und nicht aktualisiert werden.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PackingTemplateItemEntity i where i.templateId = :templateId")
    int deleteByTemplateId(@Param("templateId") UUID templateId);
}
