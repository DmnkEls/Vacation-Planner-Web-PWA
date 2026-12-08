package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TripPreviewControllerTest {

    static final UUID KNOWN = UUID.randomUUID();

    static final TripFacts FACTS = new TripFacts() {
        @Override public Optional<TripFact> factOf(UUID tripId) { return Optional.empty(); }
        @Override public List<UUID> allTripIds() { return List.of(KNOWN); }
        @Override public Optional<TripOutline> outlineOf(UUID tripId) {
            return KNOWN.equals(tripId)
                    ? Optional.of(new TripOutline(KNOWN, "Japan <2027>", new TripFact("EUR", null, null), List.of()))
                    : Optional.empty();
        }
    };

    final TripPreviewController controller = new TripPreviewController(FACTS);

    @Test
    void zeigt_den_titel_maskiert_und_das_bild_mit_voller_adresse() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerName("mein-name.duckdns.org");
        request.setServerPort(8443);

        String html = controller.trip(KNOWN, request);

        assertThat(html).contains("<meta property=\"og:title\" content=\"Japan &lt;2027&gt; · Vacation Planner\" />");
        assertThat(html).contains("content=\"https://mein-name.duckdns.org:8443/og-image.png\"");
    }

    @Test
    void unbekannte_reise_verraet_nichts() {
        String html = controller.trip(UUID.randomUUID(), new MockHttpServletRequest());

        assertThat(html).contains("<title>Vacation Planner</title>");
    }

    @Test
    void seltsamer_host_fuehrt_zu_relativem_bild() {
        assertThat(TripPreviewController.origin("https", "evil.org\"><script>")).isEmpty();
        assertThat(TripPreviewController.origin(null, null)).isEmpty();
        assertThat(TripPreviewController.origin("http", "192.168.1.35:8095")).isEqualTo("http://192.168.1.35:8095");
    }
}
