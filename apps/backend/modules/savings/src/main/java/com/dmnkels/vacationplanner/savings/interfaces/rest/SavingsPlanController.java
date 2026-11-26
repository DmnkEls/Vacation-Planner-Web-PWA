package com.dmnkels.vacationplanner.savings.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.savings.application.CreateSavingsPlanCommand;
import com.dmnkels.vacationplanner.savings.application.RecordSavingsCommand;
import com.dmnkels.vacationplanner.savings.application.SavingsPlanService;
import com.dmnkels.vacationplanner.savings.domain.SavingsPlan;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

/**
 * Sparpläne sind persönlich: jeder Teilnehmer eines Trips (auch VIEWER) führt seinen
 * eigenen Plan. Fremde Pläne sind nicht erreichbar (ADR-0007).
 */
@RestController
@RequestMapping("/api/v1")
public class SavingsPlanController {

    private final SavingsPlanService service;
    private final SavingsPlanDtoMapper mapper;
    private final TripAccess access;

    public SavingsPlanController(SavingsPlanService service, SavingsPlanDtoMapper mapper, TripAccess access) {
        this.service = service;
        this.mapper = mapper;
        this.access = access;
    }

    /** Sparplan des angemeldeten Nutzers für einen Trip anlegen/aktualisieren. */
    @PostMapping("/trips/{tripId}/savings-plan")
    public ResponseEntity<SavingsPlanResponse> upsert(@PathVariable UUID tripId,
                                                      @RequestBody @Valid CreateSavingsPlanRequest req,
                                                      Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireView(tripId, userId);
        SavingsPlan plan = service.createOrUpdate(new CreateSavingsPlanCommand(
                tripId, userId, req.targetAmount(), req.deadline(), req.currency()));
        return ResponseEntity.ok(mapper.toResponse(plan));
    }

    /** Sparplan des angemeldeten Nutzers für einen Trip abfragen. */
    @GetMapping("/trips/{tripId}/savings-plan")
    public ResponseEntity<SavingsPlanResponse> getMine(@PathVariable UUID tripId, Principal principal) {
        UUID userId = CurrentUser.id(principal);
        access.requireView(tripId, userId);
        return service.findByTripAndUser(tripId, userId)
                .map(p -> ResponseEntity.ok(mapper.toResponse(p)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Sparbetrag eintragen. */
    @PostMapping("/savings-plans/{planId}/records")
    public SavingsPlanResponse record(@PathVariable UUID planId,
                                      @RequestBody @Valid RecordSavingsRequest req,
                                      Principal principal) {
        UUID userId = CurrentUser.id(principal);
        return mapper.toResponse(service.record(new RecordSavingsCommand(planId, userId, req.amount())));
    }
}
