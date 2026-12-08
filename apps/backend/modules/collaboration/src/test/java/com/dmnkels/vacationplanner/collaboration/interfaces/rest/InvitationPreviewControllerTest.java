package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.InvitationService;
import com.dmnkels.vacationplanner.collaboration.domain.Invitation;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvitationPreviewControllerTest {

    static final UUID TRIP = UUID.randomUUID();

    final InvitationService service = mock(InvitationService.class);
    final TripFacts facts = new TripFacts() {
        @Override public Optional<TripFact> factOf(UUID id) { return Optional.empty(); }
        @Override public List<UUID> allTripIds() { return List.of(TRIP); }
        @Override public Optional<TripOutline> outlineOf(UUID id) {
            return TRIP.equals(id) ? Optional.of(new TripOutline(TRIP, "Japan <2027>",
                    new TripFact("EUR", LocalDate.of(2027, 2, 10), LocalDate.of(2027, 2, 24)), List.of())) : Optional.empty();
        }
    };
    final InvitationPreviewController controller = new InvitationPreviewController(service, facts);

    static MockHttpServletRequest request() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setScheme("https");
        r.setServerName("vp.example.org");
        r.setServerPort(8443);
        return r;
    }

    @Test
    void gueltigerLinkZeigtTitelUndZeitraumAberKeineRolle() {
        when(service.valid("abc")).thenReturn(Optional.of(
                new Invitation("abc", TRIP, ParticipantRole.EDITOR, UUID.randomUUID(), Instant.now().plusSeconds(60))));

        String html = controller.invitation("abc", request());

        assertThat(html).contains("content=\"Einladung: Japan &lt;2027&gt;\"");
        assertThat(html).contains("2027 – 24.");
        assertThat(html).contains("https://vp.example.org:8443/og-image.png");
        assertThat(html).doesNotContain("EDITOR");
    }

    @Test
    void unbekannteOderAbgelaufeneLinksVerratenNichts() {
        when(service.valid("weg")).thenReturn(Optional.empty());

        String html = controller.invitation("weg", request());

        assertThat(html).contains("content=\"Vacation Planner\"").doesNotContain("Einladung:").doesNotContain("Japan");
    }
}
