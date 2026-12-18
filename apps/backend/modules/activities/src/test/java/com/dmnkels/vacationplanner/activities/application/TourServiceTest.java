package com.dmnkels.vacationplanner.activities.application;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TourServiceTest {

    @Test
    void stopBrauchtEinenNamenUndKuerztLeereNotizen() {
        assertThatThrownBy(() -> new TourService.Stop(" ", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Namen");
        TourService.Stop s = new TourService.Stop("  Sé de Lisboa ", null, null, LocalTime.of(10, 0), "  ");
        assertThat(s.name()).isEqualTo("Sé de Lisboa");
        assertThat(s.note()).isNull();
    }

    @Test
    void koordinatenUndLaengenBleibenImGueltigenBereich() {
        assertThatThrownBy(() -> new TourService.Stop("Hafen", new BigDecimal("91"), null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Breitengrad");
        assertThatThrownBy(() -> new TourService.Tour("Ende", null, new BigDecimal("-181"), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Längengrad");
    }

    @Test
    void hoechstensZwanzigStops() {
        List<TourService.Stop> stops = java.util.stream.IntStream.range(0, TourService.MAX_STOPS + 1)
                .mapToObj(i -> new TourService.Stop("Stop " + i, null, null, null, null)).toList();
        assertThatThrownBy(() -> new TourService.Tour(null, null, null, stops))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("20");
    }

    @Test
    void tourOhneStopsIstGueltigUndLeererEndpunktWirdNull() {
        TourService.Tour t = new TourService.Tour("  ", null, null, null);
        assertThat(t.stops()).isEmpty();
        assertThat(t.endPlaceName()).isNull();
    }
}
