package com.dmnkels.vacationplanner.integrations.transfers;

import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute;
import com.dmnkels.vacationplanner.integrations.routing.RoutingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransferServiceTest {

    private final RoutingService routing = mock(RoutingService.class);
    private final TransferService service = new TransferService(routing);

    @BeforeEach
    void withoutRoute() {
        route(new DrivingRoute(0, null, "LINE", List.of()));
    }

    private void route(DrivingRoute route) {
        when(routing.route(anyDouble(), anyDouble(), anyDouble(), anyDouble())).thenReturn(route);
    }

    private static int minutes(List<TransferOption> options, String mode) {
        return options.stream().filter(o -> o.mode().equals(mode)).findFirst().orElseThrow().minutes();
    }

    @Test
    void shortDistanceOffersWalkingTaxiAndTransit() {
        // rund 1 km Luftlinie
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.7257, -9.1333);

        assertThat(options).extracting(TransferOption::mode).containsExactly("WALK", "TAXI", "TRANSIT");
        assertThat(options.get(0).meters()).isBetween(950, 1050);
    }

    @Test
    void longDistanceHasNoWalking() {
        // rund 20 km Luftlinie
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.9, -9.1333);

        assertThat(options).extracting(TransferOption::mode).containsExactly("TAXI", "TRANSIT");
    }

    @Test
    void taxiTakesTheTimeOfTheRoadRoute() {
        route(new DrivingRoute(278_000, 164, "OSRM", List.of()));

        List<TransferOption> options = service.options(38.77412, -9.13418, 37.1246, -8.52081);

        assertThat(minutes(options, "TAXI")).isEqualTo(164);
        assertThat(minutes(options, "TRANSIT")).isBetween(240, 330);
        // Die Unterkunft geht nur auf rund 100 m genau an den Routendienst
        verify(routing).route(38.774, -9.134, 37.125, -8.521);
    }

    @Test
    void longDistanceWithoutRouteIsNotEstimatedAtCitySpeed() {
        // Lissabon – Ferragudo, rund 190 km Luftlinie: mit Stadttempo waren es 601 Minuten
        List<TransferOption> options = service.options(38.7742, -9.1342, 37.1246, -8.5208);

        assertThat(minutes(options, "TAXI")).isBetween(150, 240);
        assertThat(minutes(options, "TRANSIT")).isBetween(210, 330);
    }

    @Test
    void cityDistanceKeepsCitySpeed() {
        // rund 6 km Luftlinie
        List<TransferOption> options = service.options(38.7167, -9.1333, 38.7707, -9.1333);

        assertThat(minutes(options, "TAXI")).isBetween(17, 21);
        assertThat(minutes(options, "TRANSIT")).isBetween(34, 39);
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
