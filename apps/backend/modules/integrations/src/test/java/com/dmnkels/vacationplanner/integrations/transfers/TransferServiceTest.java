package com.dmnkels.vacationplanner.integrations.transfers;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransferServiceTest {

    private final TransferService service = new TransferService();

    @Test
    void shortDistanceOffersWalkingTaxiAndTransit() {
        // rund 1 km Luftlinie
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.7257, -9.1333);

        assertThat(options).extracting(TransferOption::mode).containsExactly("WALK", "TAXI", "TRANSIT");
        assertThat(options.get(0).meters()).isBetween(950, 1050);
    }

    @Test
    void longDistanceHasNoWalking() {
        // rund 30 km Luftlinie
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.9, -9.1333);

        assertThat(options).extracting(TransferOption::mode).containsExactly("TAXI", "TRANSIT");
    }

    @Test
    void noOptionCarriesAPriceClaim() {
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.9, -9.1333);

        assertThat(options).allSatisfy(o -> assertThat(o.note()).doesNotContainIgnoringCase("€").doesNotContain("kostet"));
        assertThat(options).allSatisfy(o -> assertThat(o.mapsUrl()).startsWith("https://www.google.com/maps/dir/"));
    }

    @Test
    void rejectsInvalidCoordinates() {
        assertThatThrownBy(() -> service.options(91, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
