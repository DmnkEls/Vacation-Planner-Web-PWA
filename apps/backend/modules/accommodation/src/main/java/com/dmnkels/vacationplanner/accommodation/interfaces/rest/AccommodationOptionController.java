package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.application.AccommodationOptionInput;
import com.dmnkels.vacationplanner.accommodation.application.AccommodationService;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * Unterkunfts-Optionen (#19, #20): lesen = Teilnehmer; anlegen, ändern, Status, Reihenfolge und
 * löschen = OWNER/EDITOR. Gebuchte Unterkünfte brauchen Check-in/Check-out im Reisezeitraum.
 * Jeder Aufruf nennt die tripId – eine Option einer anderen Reise gilt als nicht vorhanden.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/accommodation-options")
public class AccommodationOptionController {

    private final AccommodationService service;
    private final TripAccess access;
    private final TripFacts trips;

    public AccommodationOptionController(AccommodationService service, TripAccess access, TripFacts trips) {
        this.service = service;
        this.access = access;
        this.trips = trips;
    }

    @GetMapping
    public List<AccommodationOptionResponse> listAccommodationOptions(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return service.list(tripId).stream().map(o -> respond(o, tripId)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccommodationOptionResponse addAccommodationOption(@PathVariable UUID tripId,
                                           @RequestBody @Valid AccommodationOptionRequest req,
                                           Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return respond(service.add(tripId, toInput(req)), tripId);
    }

    /** Ersetzt alle Details; Status und Anlegezeitpunkt bleiben. */
    @PutMapping("/{optionId}")
    public AccommodationOptionResponse updateAccommodationOption(@PathVariable UUID tripId, @PathVariable UUID optionId,
                                              @RequestBody @Valid AccommodationOptionRequest req,
                                              Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return respond(service.update(tripId, optionId, toInput(req)), tripId);
    }

    @PostMapping("/{optionId}/status")
    public AccommodationOptionResponse changeAccommodationOptionStatus(@PathVariable UUID tripId, @PathVariable UUID optionId,
                                                    @RequestBody @Valid ChangeOptionStatusRequest req,
                                                    Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return respond(service.changeStatus(tripId, optionId, req.status()), tripId);
    }

    /** Speichert die Reihenfolge aller Optionen der Reise: die IDs in der gewünschten Reihenfolge. */
    @PutMapping("/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorderAccommodationOptions(@PathVariable UUID tripId,
                                            @RequestBody @Valid AccommodationOrderRequest req,
                                            Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.reorder(tripId, req.optionIds());
    }

    @DeleteMapping("/{optionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAccommodationOption(@PathVariable UUID tripId, @PathVariable UUID optionId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, optionId);
    }

    private AccommodationOptionResponse respond(AccommodationOption option, UUID tripId) {
        return AccommodationOptionResponse.of(option, trips.factOfOrDefault(tripId).currency());
    }

    private static AccommodationOptionInput toInput(AccommodationOptionRequest req) {
        return new AccommodationOptionInput(req.name(), req.placeName(), req.latitude(), req.longitude(), req.link(),
                req.amount(), req.priceUnit(), req.nights(), req.currency(), req.exchangeRate(),
                req.freeCancellationUntil(), req.cancellationTerms(), req.board(), req.notes(),
                req.stay() == null ? null : req.stay().toDomain());
    }
}
