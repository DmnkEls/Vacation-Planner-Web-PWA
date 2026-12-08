package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import com.dmnkels.vacationplanner.common.preview.LinkPreviewPage;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Link-Vorschau für Chat-Apps (WhatsApp u. a.). Nginx leitet Anfragen von Vorschau-Bots auf {@code /trips/{id}} hierher.
 * Ohne Anmeldung liefert es nur den Titel der Reise – die Einladung, über die der Link geteilt wurde, ist die
 * Entscheidung dafür. Unbekannte Ids ergeben eine allgemeine Seite, damit nichts über Reisen verraten wird.
 */
@RestController
@RequestMapping("/api/v1/previews")
public class TripPreviewController {

    static final String FALLBACK_TITLE = LinkPreviewPage.FALLBACK_TITLE;
    static final String DESCRIPTION = LinkPreviewPage.FALLBACK_DESCRIPTION;

    private final TripFacts trips;

    public TripPreviewController(TripFacts trips) {
        this.trips = trips;
    }

    @GetMapping(value = "/trips/{tripId}", produces = MediaType.TEXT_HTML_VALUE)
    public String trip(@PathVariable UUID tripId, HttpServletRequest request) {
        String title = trips.outlineOf(tripId)
                .map(TripOutline::title)
                .filter(StringUtils::hasText)
                .map(t -> t + " · Vacation Planner")
                .orElse(FALLBACK_TITLE);
        // Scheme, Host und Port stammen aus den X-Forwarded-*-Headern des Gateways (forward-headers-strategy: framework)
        return page(title, LinkPreviewPage.originOf(request.getScheme(), request.getServerName(), request.getServerPort()));
    }

    static String origin(String proto, String host) {
        return LinkPreviewPage.origin(proto, host);
    }

    static String page(String title, String origin) {
        return LinkPreviewPage.page(title, DESCRIPTION, origin);
    }
}
