package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripOutline;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.util.UUID;

/**
 * Link-Vorschau für Chat-Apps (WhatsApp u. a.). Nginx leitet Anfragen von Vorschau-Bots auf {@code /trips/{id}} hierher.
 * Ohne Anmeldung liefert es nur den Titel der Reise – die Einladung, über die der Link geteilt wurde, ist die
 * Entscheidung dafür. Unbekannte Ids ergeben eine allgemeine Seite, damit nichts über Reisen verraten wird.
 */
@RestController
@RequestMapping("/api/v1/previews")
public class TripPreviewController {

    static final String FALLBACK_TITLE = "Vacation Planner";
    static final String DESCRIPTION = "Reise planen mit Vacation Planner";

    private final TripFacts trips;

    public TripPreviewController(TripFacts trips) {
        this.trips = trips;
    }

    @GetMapping(value = "/trips/{tripId}", produces = MediaType.TEXT_HTML_VALUE)
    public String trip(@PathVariable UUID tripId) {
        String title = trips.outlineOf(tripId)
                .map(TripOutline::title)
                .filter(StringUtils::hasText)
                .map(t -> t + " · Vacation Planner")
                .orElse(FALLBACK_TITLE);
        return page(title);
    }

    static String page(String title) {
        String t = HtmlUtils.htmlEscape(title, "UTF-8");
        return """
                <!DOCTYPE html>
                <html lang="de">
                <head>
                <meta charset="UTF-8" />
                <title>%1$s</title>
                <meta property="og:type" content="website" />
                <meta property="og:site_name" content="Vacation Planner" />
                <meta property="og:title" content="%1$s" />
                <meta property="og:description" content="%2$s" />
                <meta property="og:image" content="/og-image.png" />
                <meta property="og:image:width" content="1200" />
                <meta property="og:image:height" content="630" />
                <meta name="twitter:card" content="summary_large_image" />
                </head>
                <body></body>
                </html>
                """.formatted(t, DESCRIPTION);
    }
}
