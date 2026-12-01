package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateItem;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateItemNotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateNotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/**
 * Packlisten-Vorlagen (#50, ADR-0026): anlegen, pflegen, an eine Reise anhängen, aus einer Packliste ableiten
 * und die Einstellung „Standard für neue Reisen“. Vorlagen sind privat – jede Methode nennt den Nutzer, und
 * eine Vorlage jemand anderes gilt als nicht vorhanden (404, kein Informationsleck).
 *
 * <p>Anhängen kopiert: Die Einträge landen als eigene Einträge in der Packliste, ohne Bezug zur Vorlage.
 * Das Löschen oder Ändern einer Vorlage berührt keine Reise.
 */
@Service
public class PackingTemplateService {

    private final PackingTemplateRepository templates;
    private final PackingService packing;

    public PackingTemplateService(PackingTemplateRepository templates, PackingService packing) {
        this.templates = templates;
        this.packing = packing;
    }

    @Transactional(readOnly = true)
    public List<PackingTemplate> list(UUID userId) {
        return templates.findAllByOwnerId(userId);
    }

    @Transactional
    public PackingTemplate create(UUID userId, String name) {
        requireRoomFor(userId);
        return templates.save(PackingTemplate.create(UUID.randomUUID(), userId, name));
    }

    /** Macht aus der Packliste einer Reise eine Vorlage: alle Texte in ihrer Reihenfolge, ohne Doppelte, ohne Häkchen. */
    @Transactional
    public PackingTemplate derive(UUID userId, UUID tripId, String name) {
        requireRoomFor(userId);
        return templates.save(PackingTemplate.create(UUID.randomUUID(), userId, name).withTexts(packing.textsOf(tripId)));
    }

    @Transactional
    public PackingTemplate rename(UUID userId, UUID templateId, String name) {
        return templates.save(load(userId, templateId).withName(name));
    }

    /** Löscht die Vorlage; Packlisten, die daraus befüllt wurden, bleiben unverändert (es sind Kopien). */
    @Transactional
    public void delete(UUID userId, UUID templateId) {
        load(userId, templateId);
        templates.deleteById(templateId);
    }

    @Transactional
    public PackingTemplateItem addItem(UUID userId, UUID templateId, String text) {
        PackingTemplate saved = templates.save(load(userId, templateId).withItem(text));
        return saved.items().get(saved.items().size() - 1);
    }

    @Transactional
    public PackingTemplateItem renameItem(UUID userId, UUID templateId, UUID itemId, String text) {
        return itemOf(templates.save(load(userId, templateId).withItemText(itemId, text)), itemId);
    }

    @Transactional
    public void removeItem(UUID userId, UUID templateId, UUID itemId) {
        templates.save(load(userId, templateId).withoutItem(itemId));
    }

    @Transactional
    public List<PackingTemplateItem> reorder(UUID userId, UUID templateId, List<UUID> itemIds) {
        return templates.save(load(userId, templateId).reordered(itemIds)).items();
    }

    @Transactional(readOnly = true)
    public List<UUID> settings(UUID userId) {
        return templates.defaultTemplateIdsOf(userId);
    }

    /** Ersetzt die Standard-Vorlagen; jeder Eintrag muss eine Vorlage des Nutzers sein, Doppelte fallen weg. */
    @Transactional
    public List<UUID> saveSettings(UUID userId, List<UUID> templateIds) {
        List<UUID> next = new ArrayList<>(new LinkedHashSet<>(templateIds == null ? List.of() : templateIds));
        next.forEach(id -> load(userId, id));
        templates.saveDefaultTemplateIds(userId, next);
        return next;
    }

    /**
     * Hängt eine eigene Vorlage an die Packliste einer Reise (Rechte prüft der Controller): Die Einträge
     * werden in Vorlagen-Reihenfolge angelegt, was es dort schon gibt, wird übersprungen.
     */
    @Transactional
    public List<PackingItem> attach(UUID userId, UUID tripId, UUID templateId) {
        return packing.appendAll(tripId, load(userId, templateId).texts());
    }

    private PackingTemplate load(UUID userId, UUID templateId) {
        return templates.findById(templateId)
                .filter(t -> t.ownerId().equals(userId))
                .orElseThrow(() -> new PackingTemplateNotFoundException(templateId));
    }

    private void requireRoomFor(UUID userId) {
        if (templates.countByOwnerId(userId) >= PackingTemplate.MAX_TEMPLATES) {
            throw new IllegalArgumentException(
                    "Mehr als " + PackingTemplate.MAX_TEMPLATES + " Vorlagen passen nicht – lösche zuerst eine.");
        }
    }

    private static PackingTemplateItem itemOf(PackingTemplate template, UUID itemId) {
        return template.items().stream().filter(i -> i.id().equals(itemId)).findFirst()
                .orElseThrow(() -> new PackingTemplateItemNotFoundException(itemId));
    }
}
