package com.dmnkels.vacationplanner.savings.interfaces.rest;

import com.dmnkels.vacationplanner.savings.application.CreateSavingsPlanCommand;
import com.dmnkels.vacationplanner.savings.application.RecordSavingsCommand;
import com.dmnkels.vacationplanner.savings.application.SavingsPlanNotFoundException;
import com.dmnkels.vacationplanner.savings.application.SavingsPlanService;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class SavingsPlanController {

    private final SavingsPlanService service;
    private final SavingsPlanDtoMapper mapper;

    public SavingsPlanController(SavingsPlanService service, SavingsPlanDtoMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    /** Sparplan des angemeldeten Nutzers für einen Trip anlegen/aktualisieren. */
    @PostMapping("/trips/{tripId}/savings-plan")
    public ResponseEntity<SavingsPlanResponse> upsert(@PathVariable UUID tripId,
                                                      @RequestBody @Valid CreateSavingsPlanRequest req,
                                                      @AuthenticationPrincipal Jwt principal) {
        UUID userId = UUID.fromString(principal.getSubject());
        SavingsPlan plan = service.createOrUpdate(new CreateSavingsPlanCommand(
                tripId, userId, req.targetAmount(), req.deadline(), req.currency()));
        return ResponseEntity.ok(mapper.toResponse(plan));
    }

    /** Sparplan des angemeldeten Nutzers für einen Trip abfragen. */
    @GetMapping("/trips/{tripId}/savings-plan")
    public ResponseEntity<SavingsPlanResponse> getMine(@PathVariable UUID tripId,
                                                       @AuthenticationPrincipal Jwt principal) {
        UUID userId = UUID.fromString(principal.getSubject());
        return service.findByTripAndUser(tripId, userId)
                .map(p -> ResponseEntity.ok(mapper.toResponse(p)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Sparbetrag eintragen. */
    @PostMapping("/savings-plans/{planId}/records")
    public SavingsPlanResponse record(@PathVariable UUID planId,
                                      @RequestBody @Valid RecordSavingsRequest req,
                                      @AuthenticationPrincipal Jwt principal) {
        UUID userId = UUID.fromString(principal.getSubject());
        return mapper.toResponse(service.record(new RecordSavingsCommand(planId, userId, req.amount())));
    }

    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(SavingsPlanNotFoundException.class)
        public ResponseEntity<Map<String, Object>> notFound(SavingsPlanNotFoundException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "savings_plan_not_found", "message", ex.getMessage()));
        }
    }
}
