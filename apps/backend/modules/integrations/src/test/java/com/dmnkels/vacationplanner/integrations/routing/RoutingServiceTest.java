package com.dmnkels.vacationplanner.integrations.routing;

import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute.RoutePoint;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** OSRM zuerst, Valhalla als Ausweichoption, sonst Luftlinie. Antworten gekürzt von echten Abrufen (Köln–Bonn). */
class RoutingServiceTest {

    private static final String OSRM = "https://osrm.test/route/v1/driving/6.9603,50.9375;7.0982,50.7374?overview=simplified&geometries=geojson";
    private static final String OSRM_OK = """
            {"code":"Ok","routes":[{"legs":[],"duration":1739.9,"distance":28839.9,"geometry":{"type":"LineString",
            "coordinates":[[6.960281,50.937464],[6.963946,50.828496],[7.098211,50.737354]]}}],"waypoints":[]}""";
    private static final String VALHALLA_OK = """
            {"trip":{"legs":[{"summary":{"time":2006.43,"length":28.822},"shape":"%s"}]}}""";

    private static final class Time extends Clock {
        private Instant now = Instant.parse("2026-12-23T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final Time time = new Time();
    private final RestClient.Builder osrmBuilder = RestClient.builder().baseUrl("https://osrm.test");
    private final RestClient.Builder valhallaBuilder = RestClient.builder().baseUrl("https://valhalla.test");
    private final MockRestServiceServer osrm = MockRestServiceServer.bindTo(osrmBuilder).build();
    private final MockRestServiceServer valhalla = MockRestServiceServer.bindTo(valhallaBuilder).build();
    private final RoutingService service =
            new RoutingService(new RoutingClient(osrmBuilder, valhallaBuilder, "vacation-planner/test"), time, 0);

    private DrivingRoute koelnBonn() {
        return service.route(50.9375, 6.9603, 50.7374, 7.0982);
    }

    @Test
    void nimmtOsrmUndMerktSichDasErgebnis() {
        osrm.expect(requestTo(OSRM)).andExpect(header("User-Agent", "vacation-planner/test"))
                .andRespond(withSuccess(OSRM_OK, MediaType.APPLICATION_JSON));

        DrivingRoute route = koelnBonn();

        assertThat(route.source()).isEqualTo("OSRM");
        assertThat(route.meters()).isEqualTo(28_840);
        assertThat(route.minutes()).isEqualTo(29);
        assertThat(route.line()).hasSize(3).first().isEqualTo(new RoutePoint(50.937464, 6.960281));
        assertThat(koelnBonn()).isSameAs(route); // keine zweite Anfrage
        osrm.verify();
    }

    @Test
    void weichtAufValhallaAus() {
        osrm.expect(requestTo(OSRM)).andRespond(withServerError());
        String shape = encode(List.of(new RoutePoint(50.937464, 6.960281), new RoutePoint(50.737354, 7.098211)));
        valhalla.expect(requestTo(startsWith("https://valhalla.test/route?json=%7B%22locations%22")))
                .andRespond(withSuccess(VALHALLA_OK.formatted(shape.replace("\\", "\\\\")), MediaType.APPLICATION_JSON));

        DrivingRoute route = koelnBonn();

        assertThat(route.source()).isEqualTo("VALHALLA");
        assertThat(route.meters()).isEqualTo(28_822);
        assertThat(route.minutes()).isEqualTo(33);
        assertThat(route.line()).containsExactly(new RoutePoint(50.937464, 6.960281), new RoutePoint(50.737354, 7.098211));
        valhalla.verify();
    }

    @Test
    void ohneDienstLuftlinieOhneFahrzeitUndSpaeterNeuerVersuch() {
        osrm.expect(requestTo(OSRM)).andRespond(withServerError());
        osrm.expect(requestTo(OSRM)).andRespond(withSuccess(OSRM_OK, MediaType.APPLICATION_JSON));
        valhalla.expect(requestTo(startsWith("https://valhalla.test/route"))).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        DrivingRoute route = koelnBonn();

        assertThat(route.source()).isEqualTo("LINE");
        assertThat(route.minutes()).isNull();
        assertThat(route.meters()).isBetween(24_000, 25_000);
        assertThat(route.line()).hasSize(2);
        assertThat(koelnBonn().source()).isEqualTo("LINE"); // gemerkt, kein neuer Abruf
        time.now = time.now.plus(Duration.ofMinutes(16));
        assertThat(koelnBonn().source()).isEqualTo("OSRM");
        osrm.verify();
    }

    @Test
    void verwirftRoutenDieWeitWegVomOrtBeginnen() {
        // Start im Atlantik: OSRM antwortet mit „Ok“ und beginnt an der nächsten Straße in Portugal
        osrm.expect(requestTo(startsWith("https://osrm.test/route/v1/driving/-30.0000,0.0000;")))
                .andRespond(withSuccess(OSRM_OK.replace("[6.960281,50.937464]", "[-8.948183,37.000904]"), MediaType.APPLICATION_JSON));
        valhalla.expect(requestTo(startsWith("https://valhalla.test/route"))).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThat(service.route(0, -30, 50.7374, 7.0982).source()).isEqualTo("LINE");
    }

    @Test
    void lehntUngueltigeKoordinatenAb() {
        assertThatThrownBy(() -> service.route(91, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.route(0, Double.NaN, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void duenntLangeVerlaeufeAusUndBehaeltDieEnden() {
        List<RoutePoint> line = new java.util.ArrayList<>(Collections.nCopies(5_000, new RoutePoint(1, 1)));
        line.set(0, new RoutePoint(0, 0));
        line.set(4_999, new RoutePoint(2, 2));

        List<RoutePoint> thin = RoutingClient.thin(line);

        assertThat(thin).hasSize(RoutingClient.MAX_POINTS);
        assertThat(thin.getFirst()).isEqualTo(new RoutePoint(0, 0));
        assertThat(thin.getLast()).isEqualTo(new RoutePoint(2, 2));
    }

    private static String encode(List<RoutePoint> points) {
        StringBuilder out = new StringBuilder();
        long lat = 0;
        long lon = 0;
        for (RoutePoint p : points) {
            long nextLat = Math.round(p.lat() * 1e6);
            long nextLon = Math.round(p.lon() * 1e6);
            for (long delta : new long[] {nextLat - lat, nextLon - lon}) {
                long v = delta < 0 ? ~(delta << 1) : delta << 1;
                while (v >= 0x20) {
                    out.append((char) ((0x20 | (v & 0x1f)) + 63));
                    v >>= 5;
                }
                out.append((char) (v + 63));
            }
            lat = nextLat;
            lon = nextLon;
        }
        return out.toString();
    }
}
