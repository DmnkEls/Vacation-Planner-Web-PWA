package com.dmnkels.vacationplanner.integrations;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Wiederholte Ausfälle (ADR-0027): zählen bis zum Erfolg, dann von vorn. */
class OutagesTest {

    @Test
    void zaehltHintereinanderUndSetztNachErfolgZurueck() {
        String service = "Testdienst-" + System.nanoTime();
        Outages.failed(service, new IllegalStateException("502"));
        Outages.failed(service, new IllegalStateException("502"));
        Outages.failed(service, new IllegalStateException("502"));
        assertThat(Outages.failures(service)).isEqualTo(3);

        Outages.ok(service);
        assertThat(Outages.failures(service)).isZero();
    }
}
