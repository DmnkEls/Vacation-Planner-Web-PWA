package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.InvitationService;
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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * Link-Vorschau für Einladungslinks ({@code /join/{token}}) in Chat-Apps. Nginx leitet Anfragen von Vorschau-Bots hierher.
 * Wer den Link hat, ist eingeladen: Er sieht Titel und Zeitraum der Reise, sonst nichts (keine Rolle, keine Namen, keine
 * Teilnehmer). Unbekannte, abgelaufene und zurückgezogene Links ergeben die allgemeine Seite – es verrät also nichts, ob
 * es einen Link gibt.
 */
@RestController
@RequestMapping("/api/v1/previews")
public class InvitationPreviewController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMANY);

    private final InvitationService invitations;
    private final TripFacts trips;

    public InvitationPreviewController(InvitationService invitations, TripFacts trips) {
        this.invitations = invitations;
        this.trips = trips;
    }

    @GetMapping(value = "/invitations/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public String invitation(@PathVariable String token, HttpServletRequest request) {
        String origin = LinkPreviewPage.originOf(request.getScheme(), request.getServerName(), request.getServerPort());
        Optional<TripOutline> trip = invitations.valid(token).flatMap(i -> trips.outlineOf(i.tripId()));
        if (trip.isEmpty() || !StringUtils.hasText(trip.get().title())) {
            return LinkPreviewPage.page(LinkPreviewPage.FALLBACK_TITLE, LinkPreviewPage.FALLBACK_DESCRIPTION, origin);
        }
        return LinkPreviewPage.page("Einladung: " + trip.get().title(), description(trip.get()), origin);
    }

    static String description(TripOutline trip) {
        LocalDate start = trip.fact().startDate();
        LocalDate end = trip.fact().endDate();
        String when = start != null && end != null ? " · " + DAY.format(start) + " – " + DAY.format(end) : "";
        return "Du bist zu einer Reise eingeladen" + when + ". Plane mit im Vacation Planner.";
    }
}
