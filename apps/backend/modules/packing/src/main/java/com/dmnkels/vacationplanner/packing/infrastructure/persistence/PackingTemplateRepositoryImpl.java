package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateItem;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateRepository;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PackingTemplateRepositoryImpl implements PackingTemplateRepository {

    private final PackingTemplateJpaRepository jpa;
    private final PackingTemplateItemJpaRepository items;
    private final PackingTemplateDefaultJpaRepository defaults;

    public PackingTemplateRepositoryImpl(PackingTemplateJpaRepository jpa, PackingTemplateItemJpaRepository items,
                                         PackingTemplateDefaultJpaRepository defaults) {
        this.jpa = jpa;
        this.items = items;
        this.defaults = defaults;
    }

    @Override
    public List<PackingTemplate> findAllByOwnerId(UUID ownerId) {
        List<PackingTemplateEntity> rows = jpa.findAllByOwnerId(ownerId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<PackingTemplateItem>> byTemplate = new HashMap<>();
        for (PackingTemplateItemEntity item : items.findByTemplateIdInOrderByPositionAsc(rows.stream().map(PackingTemplateEntity::getId).toList())) {
            byTemplate.computeIfAbsent(item.getTemplateId(), k -> new ArrayList<>()).add(toDomain(item));
        }
        return rows.stream()
                .map(r -> new PackingTemplate(r.getId(), r.getOwnerId(), r.getName(), byTemplate.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    @Override
    public Optional<PackingTemplate> findById(UUID id) {
        return jpa.findById(id).map(r -> new PackingTemplate(
                r.getId(), r.getOwnerId(), r.getName(),
                items.findByTemplateIdInOrderByPositionAsc(List.of(id)).stream().map(PackingTemplateRepositoryImpl::toDomain).toList()));
    }

    @Override
    public int countByOwnerId(UUID ownerId) {
        return Math.toIntExact(jpa.countByOwnerId(ownerId));
    }

    @Override
    public PackingTemplate save(PackingTemplate template) {
        PackingTemplateEntity row = jpa.findById(template.id()).orElseGet(PackingTemplateEntity::new);
        row.setId(template.id());
        row.setOwnerId(template.ownerId());
        row.setName(template.name());
        PackingTemplateEntity saved = jpa.save(row);
        // Einträge werden als Ganzes ersetzt (Reihenfolge, Umbenennen, Entfernen) – Vorlagen sind klein.
        items.deleteByTemplateId(template.id());
        for (PackingTemplateItem item : template.items()) {
            PackingTemplateItemEntity e = new PackingTemplateItemEntity();
            e.setId(item.id());
            e.setTemplateId(template.id());
            e.setText(item.text());
            e.setPosition(item.position());
            items.save(e);
        }
        return new PackingTemplate(saved.getId(), saved.getOwnerId(), saved.getName(), template.items());
    }

    @Override
    public void deleteById(UUID id) {
        items.deleteByTemplateId(id); // die Datenbank würde über CASCADE miträumen; explizit, damit nichts hängen bleibt
        jpa.deleteById(id);
    }

    @Override
    public List<UUID> defaultTemplateIdsOf(UUID ownerId) {
        return defaults.findByUserIdOrderByPositionAsc(ownerId).stream().map(PackingTemplateDefaultEntity::getTemplateId).toList();
    }

    @Override
    public void saveDefaultTemplateIds(UUID ownerId, List<UUID> templateIds) {
        defaults.deleteByUserId(ownerId);
        for (int i = 0; i < templateIds.size(); i++) {
            defaults.save(new PackingTemplateDefaultEntity(ownerId, templateIds.get(i), i));
        }
    }

    private static PackingTemplateItem toDomain(PackingTemplateItemEntity e) {
        return new PackingTemplateItem(e.getId(), e.getText(), e.getPosition());
    }
}
