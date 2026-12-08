package com.dmnkels.vacationplanner.integrations.flights;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class FlightPollingTest {

    private static final Instant DEPARTURE = Instant.parse("2026-12-08T10:00:00Z");
    private static final Instant ARRIVAL = Instant.parse("2026-12-08T18:00:00Z");

    @Test
    void abstandWirdKuerzerJeNaeherDerAbflug() {
        assertThat(FlightPolling.interval(DEPARTURE, DEPARTURE.minus(Duration.ofHours(30)))).isEqualTo(Duration.ofHours(6));
        assertThat(FlightPolling.interval(DEPARTURE, DEPARTURE.minus(Duration.ofHours(8)))).isEqualTo(Duration.ofHours(2));
        assertThat(FlightPolling.interval(DEPARTURE, DEPARTURE.minus(Duration.ofHours(1)))).isEqualTo(Duration.ofMinutes(30));
        assertThat(FlightPolling.interval(DEPARTURE, DEPARTURE.plus(Duration.ofHours(2)))).isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    void ersteAbfrageErstAbVierzigAchtStundenVorAbflug() {
        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, null, false, DEPARTURE.minus(Duration.ofHours(49)))).isFalse();
        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, null, false, DEPARTURE.minus(Duration.ofHours(47)))).isTrue();
    }

    @Test
    void wartetBisDerAbstandUmIst() {
        Instant now = DEPARTURE.minus(Duration.ofHours(1));

        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, now.minus(Duration.ofMinutes(10)), false, now)).isFalse();
        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, now.minus(Duration.ofMinutes(30)), false, now)).isTrue();
    }

    @Test
    void nachLandungOderAusfallOderZuSpaetNichtMehr() {
        Instant now = DEPARTURE.plus(Duration.ofHours(2));

        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, null, true, now)).isFalse();
        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, null, false, ARRIVAL.plus(Duration.ofHours(3)))).isFalse();
        assertThat(FlightPolling.due(DEPARTURE, ARRIVAL, null, false, now)).isTrue();
    }
}
