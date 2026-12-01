package com.dmnkels.vacationplanner.packing.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Packlisten-Vorlagen einer Person und ihre Einstellung „Standard für neue Reisen“ (#50). */
public interface PackingTemplateRepository {

    /** Alle Vorlagen der Person, alphabetisch nach Name, mit Einträgen in Reihenfolge. */
    List<PackingTemplate> findAllByOwnerId(UUID ownerId);

    Optional<PackingTemplate> findById(UUID id);

    /** Zahl der Vorlagen der Person – die Obergrenze {@link PackingTemplate#MAX_TEMPLATES} wird beim Anlegen geprüft. */
    int countByOwnerId(UUID ownerId);

    /** Speichert die Vorlage und ersetzt ihre Einträge. */
    PackingTemplate save(PackingTemplate template);

    /** Löscht die Vorlage mit ihren Einträgen; Packlisten, die daraus befüllt wurden, bleiben unverändert. */
    void deleteById(UUID id);

    /** Die Vorlagen, mit denen neue Reisen dieser Person starten – in der gespeicherten Folge. */
    List<UUID> defaultTemplateIdsOf(UUID ownerId);

    /** Ersetzt die Standard-Vorlagen der Person. */
    void saveDefaultTemplateIds(UUID ownerId, List<UUID> templateIds);
}
