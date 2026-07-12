package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.trips.application.CreateTripCommand;
import com.dmnkels.vacationplanner.trips.application.TripNotFoundException;
import com.dmnkels.vacationplanner.trips.application.TripService;
import com.dmnkels.vacationplanner.trips.application.UpdateTripCommand;
import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips")
public class TripController {

    private final TripService service;
    private final TripDtoMapper mapper;

    public TripController(TripService service, TripDtoMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<TripResponse> create(@RequestBody @Valid TripCreateRequest req,
                                               @AuthenticationPrincipal Jwt principal) {
        // Organisator kommt aus dem authentifizierten Token (Keycloak 'sub'), nicht aus dem Body.
        UUID organizerId = UUID.fromString(principal.getSubject());
        Trip trip = service.create(new CreateTripCommand(
                req.title(), req.destination(), req.startDate(), req.endDate(),
                req.currency(), organizerId));
        return ResponseEntity.created(URI.create("/api/v1/trips/" + trip.getId()))
                .body(mapper.toResponse(trip));
    }

    @GetMapping
    public List<TripResponse> list() {
        return mapper.toResponseList(service.findAll());
    }

    @GetMapping("/{id}")
    public TripResponse get(@PathVariable UUID id) {
        return service.findById(id)
                .map(mapper::toResponse)
                .orElseThrow(() -> new TripNotFoundException(id));
    }

    @PutMapping("/{id}")
    public TripResponse update(@PathVariable UUID id, @RequestBody @Valid TripUpdateRequest req) {
        PaymentTerms terms = req.paymentTerms() == null ? null : new PaymentTerms(
                req.paymentTerms().depositAmount(),
                req.paymentTerms().depositPercent(),
                req.paymentTerms().depositDueDate(),
                req.paymentTerms().balanceAmount(),
                req.paymentTerms().balanceDueDate());
        Trip trip = service.update(id, new UpdateTripCommand(
                req.title(), req.destination(), req.startDate(), req.endDate(), terms));
        return mapper.toResponse(trip);
    }

    @PostMapping("/{id}/publish")
    public TripResponse publish(@PathVariable UUID id) {
        return mapper.toResponse(service.publish(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    /** Übersetzt TripNotFoundException → 404. */
    @RestControllerAdvice
    static class ApiExceptionHandler extends ResponseEntityExceptionHandler {

        @ExceptionHandler(TripNotFoundException.class)
        public ResponseEntity<Map<String, Object>> handleNotFound(TripNotFoundException ex) {
            Map<String, Object> body = Map.of(
                    "error", "trip_not_found",
                    "tripId", ex.tripId().toString(),
                    "message", ex.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
        }
    }
}
