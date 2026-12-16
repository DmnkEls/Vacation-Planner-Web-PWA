package com.dmnkels.vacationplanner.itinerary.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.itinerary.application.ItineraryService;
import com.dmnkels.vacationplanner.itinerary.application.RouteInput;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Strecken einer Reise (#21): lesen = Teilnehmer; anlegen, ändern und löschen = OWNER/EDITOR.
 * Mit {@code ?on=JJJJ-MM-TT} nur die Strecken eines Tages – der Tagesplan (#23) baut darauf.
 * Jeder Aufruf nennt die tripId – eine Strecke einer anderen Reise gilt als nicht vorhanden.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/routes")
public class RouteController {

    private final ItineraryService service;
    private final TripAccess access;

    public RouteController(ItineraryService service, TripAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping
    public List<RouteResponse> listRoutes(@PathVariable UUID tripId,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on,
                                          Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return (on == null ? service.list(tripId) : service.listOnDay(tripId, on))
                .stream().map(RouteResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RouteResponse addRoute(@PathVariable UUID tripId, @RequestBody @Valid RouteRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return RouteResponse.of(service.add(tripId, toInput(req)));
    }

    /** Ersetzt alle Details; id und Anlegezeitpunkt bleiben. */
    @PutMapping("/{routeId}")
    public RouteResponse updateRoute(@PathVariable UUID tripId, @PathVariable UUID routeId,
                                     @RequestBody @Valid RouteRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return RouteResponse.of(service.update(tripId, routeId, toInput(req)));
    }

    @DeleteMapping("/{routeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeRoute(@PathVariable UUID tripId, @PathVariable UUID routeId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, routeId);
    }

    private static RouteInput toInput(RouteRequest req) {
        return new RouteInput(req.mode(), req.from().toDomain(), req.to().toDomain(), req.departureAt(),
                req.arrivalAt(), req.number(), req.bookingReference(), req.seat(), req.luggage(), req.amount(),
                req.currency(), req.exchangeRate(), req.link(), req.notes(), req.carKind());
    }
}
