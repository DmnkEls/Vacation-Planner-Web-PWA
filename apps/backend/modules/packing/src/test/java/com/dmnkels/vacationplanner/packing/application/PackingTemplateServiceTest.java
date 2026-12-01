package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateItemNotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateNotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Service mit einem Speicher statt Datenbank – die Abläufe gegen die echte DB prüft {@code PackingTemplateFlowIT}. */
class PackingTemplateServiceTest {

    /** Nachbildung des Repository: ersetzt Einträge beim Speichern wie die echte Implementierung. */
    static class MemoryTemplates implements PackingTemplateRepository {
        final Map<UUID, PackingTemplate> rows = new LinkedHashMap<>();
        final Map<UUID, List<UUID>> defaults = new HashMap<>();

        @Override
        public List<PackingTemplate> findAllByOwnerId(UUID ownerId) {
            return rows.values().stream().filter(t -> t.ownerId().equals(ownerId)).toList();
        }

        @Override
        public Optional<PackingTemplate> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public int countByOwnerId(UUID ownerId) {
            return (int) rows.values().stream().filter(t -> t.ownerId().equals(ownerId)).count();
        }

        @Override
        public PackingTemplate save(PackingTemplate template) {
            rows.put(template.id(), template);
            return template;
        }

        @Override
        public void deleteById(UUID id) {
            rows.remove(id);
            // CASCADE der Datenbank: Standard-Einträge verweisen nie auf eine gelöschte Vorlage
            defaults.values().forEach(l -> l.remove(id));
        }

        @Override
        public List<UUID> defaultTemplateIdsOf(UUID ownerId) {
            return defaults.getOrDefault(ownerId, List.of());
        }

        @Override
        public void saveDefaultTemplateIds(UUID ownerId, List<UUID> templateIds) {
            defaults.put(ownerId, new ArrayList<>(templateIds));
        }
    }

    /** Packlisten-Speicher, damit „anhängen“ echt gerechnet wird. */
    static class MemoryItems implements com.dmnkels.vacationplanner.packing.domain.PackingItemRepository {
        final Map<UUID, PackingItem> rows = new LinkedHashMap<>();

        @Override
        public PackingItem save(PackingItem item) {
            rows.put(item.id(), item);
            return item;
        }

        @Override
        public Optional<PackingItem> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public List<PackingItem> findByTripId(UUID tripId) {
            return rows.values().stream().filter(i -> i.tripId().equals(tripId)).toList();
        }

        @Override
        public void deleteById(UUID id) {
            rows.remove(id);
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            rows.values().removeIf(i -> i.tripId().equals(tripId));
        }
    }

    final UUID me = UUID.randomUUID();
    final UUID someoneElse = UUID.randomUUID();
    final UUID tripA = UUID.randomUUID();
    final UUID tripB = UUID.randomUUID();

    final MemoryTemplates templates = new MemoryTemplates();
    final MemoryItems items = new MemoryItems();
    final PackingTemplateService service = new PackingTemplateService(templates, new PackingService(items));

    @Test
    void createRenameAndList() {
        PackingTemplate created = service.create(me, "  Wochenendtrip ");
        assertThat(created.name()).isEqualTo("Wochenendtrip");
        assertThat(service.list(me)).extracting(PackingTemplate::name).containsExactly("Wochenendtrip");
        assertThat(service.list(someoneElse)).isEmpty();

        assertThat(service.rename(me, created.id(), "Städtetrip").name()).isEqualTo("Städtetrip");
        assertThat(service.list(me)).extracting(PackingTemplate::name).containsExactly("Städtetrip");
    }

    @Test
    void someoneElsesTemplateIsNotFound() {
        PackingTemplate theirs = service.create(someoneElse, "Geheim");

        assertThatThrownBy(() -> service.rename(me, theirs.id(), "Meins"))
                .isInstanceOf(PackingTemplateNotFoundException.class);
        assertThatThrownBy(() -> service.delete(me, theirs.id()))
                .isInstanceOf(PackingTemplateNotFoundException.class);
        assertThatThrownBy(() -> service.attach(me, tripA, theirs.id()))
                .isInstanceOf(PackingTemplateNotFoundException.class);
        assertThatThrownBy(() -> service.saveSettings(me, List.of(theirs.id())))
                .isInstanceOf(PackingTemplateNotFoundException.class);
        assertThat(templates.rows).containsKey(theirs.id());
        assertThat(items.rows).isEmpty();
    }

    @Test
    void itemsCanBeAddedRenamedRemovedAndReordered() {
        PackingTemplate camping = service.create(me, "Camping");
        service.addItem(me, camping.id(), "Zelt");
        service.addItem(me, camping.id(), "Schlafsack");
        PackingTemplate two = templates.rows.get(camping.id());
        UUID zelt = two.items().get(0).id();
        UUID schlafsack = two.items().get(1).id();

        assertThat(service.renameItem(me, camping.id(), zelt, "kleines Zelt").text()).isEqualTo("kleines Zelt");
        assertThat(service.reorder(me, camping.id(), List.of(schlafsack, zelt)))
                .extracting("text").containsExactly("Schlafsack", "kleines Zelt");
        service.removeItem(me, camping.id(), zelt);

        assertThat(templates.rows.get(camping.id()).texts()).containsExactly("Schlafsack");
        assertThatThrownBy(() -> service.removeItem(me, camping.id(), zelt))
                .isInstanceOf(PackingTemplateItemNotFoundException.class);
    }

    @Test
    void attachCopiesIntoTheTripWithoutDuplicates() {
        PackingTemplate created = service.create(me, "Camping");
        service.addItem(me, created.id(), "Zelt");
        service.addItem(me, created.id(), "Schlafsack");
        new PackingService(items).add(tripA, "zelt");

        List<PackingItem> created1 = service.attach(me, tripA, created.id());
        List<PackingItem> created2 = service.attach(me, tripB, created.id());

        assertThat(created1).extracting(PackingItem::text).containsExactly("Schlafsack");
        assertThat(created2).extracting(PackingItem::text).containsExactly("Zelt", "Schlafsack");
        // Zwei Reisen, zwei unabhängige Häkchen
        PackingItem inA = created1.get(0);
        PackingItem inB = created2.get(1);
        assertThat(inA.id()).isNotEqualTo(inB.id());
    }

    @Test
    void deletingTheTemplateLeavesTheTripsAlone() {
        PackingTemplate created = service.create(me, "Camping");
        service.addItem(me, created.id(), "Zelt");
        service.attach(me, tripA, created.id());

        service.delete(me, created.id());

        assertThat(service.list(me)).isEmpty();
        assertThat(new PackingService(items).textsOf(tripA)).containsExactly("Zelt");
    }

    @Test
    void deriveTakesTheTextsOfTheTripOnceEach() {
        new PackingService(items).add(tripA, "Pass");
        new PackingService(items).add(tripA, "pass");
        new PackingService(items).add(tripA, "Sonnencreme");

        PackingTemplate derived = service.derive(me, tripA, "Handgepäck");

        assertThat(derived.texts()).containsExactly("Pass", "Sonnencreme");
        assertThat(derived.ownerId()).isEqualTo(me);
    }

    @Test
    void settingsOnlyAcceptOwnTemplatesAndDropDuplicates() {
        PackingTemplate a = service.create(me, "A");
        PackingTemplate b = service.create(me, "B");
        PackingTemplate theirs = service.create(someoneElse, "C");

        assertThat(service.settings(me)).isEmpty();
        assertThat(service.saveSettings(me, List.of(b.id(), a.id(), b.id())))
                .containsExactly(b.id(), a.id());
        assertThat(service.settings(me)).containsExactly(b.id(), a.id());
        assertThatThrownBy(() -> service.saveSettings(me, List.of(theirs.id())))
                .isInstanceOf(PackingTemplateNotFoundException.class);
        assertThat(service.saveSettings(me, List.of())).isEmpty();
    }

    @Test
    void deletingADefaultTemplateDropsItFromTheSettings() {
        PackingTemplate a = service.create(me, "A");
        PackingTemplate b = service.create(me, "B");
        service.saveSettings(me, List.of(a.id(), b.id()));

        service.delete(me, a.id());

        assertThat(service.settings(me)).containsExactly(b.id());
    }

    @Test
    void atMostFiftyTemplatesPerPerson() {
        for (int i = 0; i < PackingTemplate.MAX_TEMPLATES; i++) {
            service.create(me, "Vorlage " + i);
        }

        assertThatThrownBy(() -> service.create(me, "Zu viel"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("50");
        assertThatThrownBy(() -> service.derive(me, tripA, "Zu viel"))
                .isInstanceOf(IllegalArgumentException.class);
        // jemand anderes ist davon nicht betroffen
        assertThat(service.create(someoneElse, "Meins").name()).isEqualTo("Meins");
    }
}
