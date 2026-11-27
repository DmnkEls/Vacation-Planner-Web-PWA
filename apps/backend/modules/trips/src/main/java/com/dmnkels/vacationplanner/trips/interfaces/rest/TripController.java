package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.trips.application.CreateTripCommand;
import com.dmnkels.vacationplanner.trips.application.TripNotFoundException;
import com.dmnkels.vacationplanner.trips.application.TripService;
import com.dmnkels.vacationplanner.trips.application.UpdateTripCommand;
import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * Trips-REST-API. Rechte (ADR-0007): anlegen = jeder Angemeldete; lesen = Teilnehmer;
 * ändern und Status wechseln = OWNER/EDITOR; löschen = OWNER.
 */
@RestController
@RequestMapping("/api/v1/trips")
public class TripController {

    private final TripService service;
    private final TripDtoMapper mapper;
    private final TripAccess access;

    public TripController(TripService service, TripDtoMapper mapper, TripAccess access) {
        this.service = service;
        this.mapper = mapper;
        this.access = access;
    }

    @PostMapping
    public ResponseEntity<TripResponse> create(@RequestBody @Valid TripCreateRequest req, Principal principal) {
        // Organisator kommt aus dem authentifizierten Token (Keycloak 'sub'), nicht aus dem Body.
        UUID organizerId = CurrentUser.id(principal);
        Trip trip = service.create(new CreateTripCommand(
                req.title(), req.destination(), req.startDate(), req.endDate(),
                req.currency(), organizerId, req.latitude(), req.longitude()));
        return ResponseEntity.created(URI.create("/api/v1/trips/" + trip.getId()))
                .body(mapper.toResponse(trip));
    }

    @GetMapping
    public List<TripResponse> list(Principal principal) {
        return mapper.toResponseList(service.findAllFor(CurrentUser.id(principal)));
    }

    @GetMapping("/{id}")
    public TripResponse get(@PathVariable UUID id, Principal principal) {
        access.requireView(id, CurrentUser.id(principal));
        return service.findById(id)
                .map(mapper::toResponse)
                .orElseThrow(() -> new TripNotFoundException(id));
    }

    @PutMapping("/{id}")
    public TripResponse update(@PathVariable UUID id, @RequestBody @Valid TripUpdateRequest req, Principal principal) {
        access.requireEdit(id, CurrentUser.id(principal));
        PaymentTerms terms = req.paymentTerms() == null ? null : new PaymentTerms(
                req.paymentTerms().depositAmount(),
                req.paymentTerms().depositPercent(),
                req.paymentTerms().depositDueDate(),
                req.paymentTerms().balanceAmount(),
                req.paymentTerms().balanceDueDate());
        Trip trip = service.update(id, new UpdateTripCommand(
                req.title(), req.destination(), req.startDate(), req.endDate(), terms,
                req.latitude(), req.longitude(), req.version(), req.periodChangeConfirmed()));
        return mapper.toResponse(trip);
    }

    /**
     * Statuswechsel nach dem Statusmodell (#15): IDEA → RESERVED → PLANNED → BOOKED → ARCHIVED.
     * Beim Reservieren wahlweise mit {@code periodId} für einen der gesammelten Zeiträume (#18).
     */
    @PostMapping("/{id}/status")
    public TripResponse changeStatus(@PathVariable UUID id, @RequestBody @Valid ChangeTripStatusRequest req,
                                     Principal principal) {
        access.requireEdit(id, CurrentUser.id(principal));
        return mapper.toResponse(service.changeStatus(id, req.status(), req.periodId()));
    }

    /** Möglichen Zeitraum anlegen (#17): `{"startDate": "2027-06-12", "endDate": "2027-06-18", "preferred": true}`. */
    @PostMapping("/{id}/periods")
    public ResponseEntity<TripResponse> addPeriod(@PathVariable UUID id,
                                                  @RequestBody @Valid TripPeriodOptionRequest req,
                                                  Principal principal) {
        access.requireEdit(id, CurrentUser.id(principal));
        UUID optionId = UUID.randomUUID();
        Trip trip = service.addPeriod(id, optionId, req.startDate(), req.endDate(), req.preferred());
        return ResponseEntity.created(URI.create("/api/v1/trips/" + id + "/periods/" + optionId))
                .body(mapper.toResponse(trip));
    }

    /** Markierung „bevorzugt“ eines möglichen Zeitraums setzen oder zurücknehmen (#17). */
    @PutMapping("/{id}/periods/{periodId}")
    public TripResponse setPeriodPreferred(@PathVariable UUID id, @PathVariable UUID periodId,
                                           @RequestBody @Valid TripPeriodPreferenceRequest req,
                                           Principal principal) {
        access.requireEdit(id, CurrentUser.id(principal));
        return mapper.toResponse(service.setPeriodPreferred(id, periodId, req.preferred()));
    }

    @DeleteMapping("/{id}/periods/{periodId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePeriod(@PathVariable UUID id, @PathVariable UUID periodId, Principal principal) {
        access.requireEdit(id, CurrentUser.id(principal));
        service.removePeriod(id, periodId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, Principal principal) {
        access.requireOwner(id, CurrentUser.id(principal));
        service.delete(id);
    }
}
