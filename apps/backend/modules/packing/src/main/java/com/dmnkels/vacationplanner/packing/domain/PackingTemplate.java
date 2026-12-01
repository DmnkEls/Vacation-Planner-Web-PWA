package com.dmnkels.vacationplanner.packing.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Packlisten-Vorlage (#50, ADR-0026): Name und Einträge in fester Reihenfolge, gehört einer Person.
 * Das Anhängen kopiert die Einträge in eine Packliste – die Vorlage weiß nichts von Reisen.
 */
public record PackingTemplate(UUID id, UUID ownerId, String name, List<PackingTemplateItem> items) {

    /** Höchstens so viele Einträge je Vorlage – eine Packliste mit mehr ist niemandem zu lesen. */
    public static final int MAX_ITEMS = 100;
    /** Höchstens so viele Vorlagen je Person. */
    public static final int MAX_TEMPLATES = 50;
    public static final int MAX_NAME_LENGTH = 80;

    public PackingTemplate {
        items = List.copyOf(items);
    }

    public static PackingTemplate create(UUID id, UUID ownerId, String name) {
        return new PackingTemplate(id, ownerId, cleanName(name), List.of());
    }

    public static String cleanName(String name) {
        String value = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Die Vorlage braucht einen Namen.");
        }
        if (value.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Der Name darf höchstens " + MAX_NAME_LENGTH + " Zeichen lang sein.");
        }
        return value;
    }

    /**
     * Alle Einträge mit einem Schlag – beim Ableiten aus einer Packliste. Was es in der Vorlage schon gibt
     * (die Packliste darf denselben Text zweimal enthalten), wird übersprungen.
     */
    public PackingTemplate withTexts(Iterable<String> texts) {
        PackingTemplate result = this;
        for (String text : texts) {
            String value = PackingText.clean(text);
            if (result.items.stream().anyMatch(i -> PackingText.same(i.text(), value))) {
                continue;
            }
            result = result.withItem(value);
        }
        return result;
    }

    /** Hängt einen Eintrag ans Ende; derselbe Text (unabhängig von Groß-/Kleinschreibung) steht nur einmal. */
    public PackingTemplate withItem(String text) {
        String value = PackingText.clean(text);
        if (items.size() >= MAX_ITEMS) {
            throw new IllegalArgumentException(
                    "Mehr als " + MAX_ITEMS + " Einträge passen nicht in eine Vorlage – entferne zuerst einen.");
        }
        if (items.stream().anyMatch(i -> PackingText.same(i.text(), value))) {
            throw new IllegalArgumentException("Dieser Eintrag steht schon in der Vorlage.");
        }
        List<PackingTemplateItem> next = new ArrayList<>(items);
        next.add(new PackingTemplateItem(UUID.randomUUID(), value, items.size()));
        return new PackingTemplate(id, ownerId, name, next);
    }

    public PackingTemplate withName(String name) {
        return new PackingTemplate(id, ownerId, cleanName(name), items);
    }

    /** Benennt einen Eintrag um; die Reihenfolge bleibt. Ein fremder Eintrag gilt als nicht vorhanden. */
    public PackingTemplate withItemText(UUID itemId, String text) {
        String value = PackingText.clean(text);
        List<PackingTemplateItem> next = new ArrayList<>(items.size());
        boolean found = false;
        for (PackingTemplateItem item : items) {
            if (item.id().equals(itemId)) {
                found = true;
                if (!PackingText.same(item.text(), value) && hasText(value, itemId)) {
                    throw new IllegalArgumentException("Dieser Eintrag steht schon in der Vorlage.");
                }
                next.add(item.withText(value));
            } else {
                next.add(item);
            }
        }
        if (!found) {
            throw new PackingTemplateItemNotFoundException(itemId);
        }
        return new PackingTemplate(id, ownerId, name, next);
    }

    /** Entfernt einen Eintrag und schließt die Lücke in der Reihenfolge. */
    public PackingTemplate withoutItem(UUID itemId) {
        List<PackingTemplateItem> next = new ArrayList<>();
        for (PackingTemplateItem item : items) {
            if (!item.id().equals(itemId)) {
                next.add(item.atPosition(next.size()));
            }
        }
        if (next.size() == items.size()) {
            throw new PackingTemplateItemNotFoundException(itemId);
        }
        return new PackingTemplate(id, ownerId, name, next);
    }

    /**
     * Neue Reihenfolge: {@code itemIds} müssen genau die Einträge der Vorlage nennen, jeden genau einmal
     * – sonst blieben beim Rest Lücken (422 mit Nutzertext).
     */
    public PackingTemplate reordered(List<UUID> itemIds) {
        Set<UUID> expected = new HashSet<>();
        items.forEach(i -> expected.add(i.id()));
        Set<UUID> given = new HashSet<>();
        for (UUID id : itemIds == null ? List.<UUID>of() : itemIds) {
            if (!expected.contains(id) || !given.add(id)) {
                throw new IllegalArgumentException("Die Reihenfolge passt nicht zu den Einträgen der Vorlage – bitte neu laden.");
            }
        }
        if (given.size() != expected.size()) {
            throw new IllegalArgumentException("Die Reihenfolge passt nicht zu den Einträgen der Vorlage – bitte neu laden.");
        }
        List<PackingTemplateItem> next = new ArrayList<>(items.size());
        for (int i = 0; i < itemIds.size(); i++) {
            UUID id = itemIds.get(i);
            next.add(items.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow().atPosition(i));
        }
        return new PackingTemplate(id, ownerId, name, next);
    }

    /** Die Texte in Reihenfolge der Einträge – das ist es, was beim Anhängen in eine Packliste wandert. */
    public List<String> texts() {
        return items.stream().map(PackingTemplateItem::text).toList();
    }

    private boolean hasText(String text, UUID exceptItemId) {
        return items.stream().anyMatch(i -> !i.id().equals(exceptItemId) && PackingText.same(i.text(), text));
    }
}
