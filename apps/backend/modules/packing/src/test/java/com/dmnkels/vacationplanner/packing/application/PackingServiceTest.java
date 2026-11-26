package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import com.dmnkels.vacationplanner.packing.domain.PackingItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
    void toggleFlipsCheckedFlag() {
        PackingItem item = new PackingItem(UUID.randomUUID(), trip, "Sonnencreme", false);
        when(items.findById(item.id())).thenReturn(Optional.of(item));
        when(items.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.toggle(trip, item.id()).checked()).isTrue();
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
