package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PackingTripStarterTest {

    final UUID organizer = UUID.randomUUID();
    final UUID trip = UUID.randomUUID();

    final PackingTemplateRepository templates = mock(PackingTemplateRepository.class);
    final PackingService packing = mock(PackingService.class);
    final PackingTripStarter starter = new PackingTripStarter(templates, packing);

    @Test
    void newTripGetsTheDefaultTemplatesInTheirOrder() {
        PackingTemplate a = PackingTemplate.create(UUID.randomUUID(), organizer, "A").withItem("Zelt");
        PackingTemplate b = PackingTemplate.create(UUID.randomUUID(), organizer, "B").withItem("Schlafsack");
        when(templates.defaultTemplateIdsOf(organizer)).thenReturn(List.of(b.id(), a.id()));
        when(templates.findById(b.id())).thenReturn(java.util.Optional.of(b));
        when(templates.findById(a.id())).thenReturn(java.util.Optional.of(a));

        starter.onStart(trip, organizer);

        verify(packing).appendAll(trip, List.of("Schlafsack"));
        verify(packing).appendAll(trip, List.of("Zelt"));
    }

    @Test
    void withoutDefaultsNothingHappens() {
        when(templates.defaultTemplateIdsOf(organizer)).thenReturn(List.of());

        starter.onStart(trip, organizer);

        verify(packing, never()).appendAll(any(), anyList());
    }

    @Test
    void aTemplateOfSomeoneElseOrAGoneOneIsIgnored() {
        UUID gone = UUID.randomUUID();
        PackingTemplate foreign = PackingTemplate.create(UUID.randomUUID(), UUID.randomUUID(), "Fremd").withItem("Pass");
        when(templates.defaultTemplateIdsOf(organizer)).thenReturn(List.of(gone, foreign.id()));
        when(templates.findById(gone)).thenReturn(java.util.Optional.empty());
        when(templates.findById(foreign.id())).thenReturn(java.util.Optional.of(foreign));

        starter.onStart(trip, organizer);

        verify(packing, never()).appendAll(any(), anyList());
        assertThat(foreign.ownerId()).isNotEqualTo(organizer);
    }
}
