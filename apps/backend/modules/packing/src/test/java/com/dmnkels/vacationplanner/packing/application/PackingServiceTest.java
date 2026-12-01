package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PackingServiceTest {

    @Mock
    PackingItemRepository items;

    @InjectMocks
    PackingService service;

    final UUID trip = UUID.randomUUID();
    final UUID otherTrip = UUID.randomUUID();

    @Test
    void addRejectsBlankText() {
        assertThatThrownBy(() -> service.add(trip, "  ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void addComesAfterTheExistingEntries() {
        // Alte Einträge stehen bei 0 – ein neuer kommt hinter die höchste Stelle.
        when(items.findByTripId(trip)).thenReturn(List.of(
                new PackingItem(UUID.randomUUID(), trip, "Pass", false, 0),
                new PackingItem(UUID.randomUUID(), trip, "Sonnencreme", false, 2)));
        when(items.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PackingItem created = service.add(trip, "  Zahnbürste ");

        assertThat(created.text()).isEqualTo("Zahnbürste");
        assertThat(created.position()).isEqualTo(3);
    }

    @Test
    void appendSkipsWhatTheListAlreadyHas() {
        when(items.findByTripId(trip)).thenReturn(List.of(
                new PackingItem(UUID.randomUUID(), trip, "pass", true, 0)));
        when(items.save(any())).thenAnswer(inv -> inv.getArgument(0));

        List<PackingItem> created = service.appendAll(trip, List.of("Pass", " Sonnencreme ", "Zahnbürste", "SONNENCREME"));

        assertThat(created).extracting(PackingItem::text).containsExactly("Sonnencreme", "Zahnbürste");
        assertThat(created).extracting(PackingItem::checked).containsOnly(false);
        assertThat(created).extracting(PackingItem::position).containsExactly(1, 2);
    }

    @Test
    void appendRejectsAnEmptyText() {
        when(items.findByTripId(trip)).thenReturn(List.of());

        // Bricht mitten drin → die Transaktion des Aufrufers macht alles zurück; nichts bleibt halb angehängt.
        assertThatThrownBy(() -> service.appendAll(trip, List.of("Pass", "   ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("leer");
    }

    @Test
    void textsOfReturnsTheListInOrder() {
        when(items.findByTripId(trip)).thenReturn(List.of(
                new PackingItem(UUID.randomUUID(), trip, "Pass", false, 0),
                new PackingItem(UUID.randomUUID(), trip, "Sonnencreme", true, 1)));

        assertThat(service.textsOf(trip)).containsExactly("Pass", "Sonnencreme");
    }

    @Test
    void toggleFlipsCheckedFlag() {
        PackingItem item = new PackingItem(UUID.randomUUID(), trip, "Sonnencreme", false);
        when(items.findById(item.id())).thenReturn(Optional.of(item));
        when(items.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.toggle(trip, item.id()).checked()).isTrue();
    }

    @Test
    void toggleKeepsThePosition() {
        PackingItem item = new PackingItem(UUID.randomUUID(), trip, "Sonnencreme", false, 4);
        when(items.findById(item.id())).thenReturn(Optional.of(item));
        when(items.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.toggle(trip, item.id()).position()).isEqualTo(4);
    }

    @Test
    void toggleOfItemFromAnotherTripIsNotFound() {
        PackingItem item = new PackingItem(UUID.randomUUID(), otherTrip, "Pass", false);
        when(items.findById(item.id())).thenReturn(Optional.of(item));

        assertThatThrownBy(() -> service.toggle(trip, item.id())).isInstanceOf(PackingItemNotFoundException.class);
        verify(items, never()).save(any());
    }

    @Test
    void removeOfItemFromAnotherTripIsNotFound() {
        PackingItem item = new PackingItem(UUID.randomUUID(), otherTrip, "Pass", false);
        when(items.findById(item.id())).thenReturn(Optional.of(item));

        assertThatThrownBy(() -> service.remove(trip, item.id())).isInstanceOf(PackingItemNotFoundException.class);
        verify(items, never()).deleteById(any());
    }
}
