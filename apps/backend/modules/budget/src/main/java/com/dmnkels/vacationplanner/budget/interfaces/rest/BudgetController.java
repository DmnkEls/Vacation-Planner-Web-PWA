package com.dmnkels.vacationplanner.budget.interfaces.rest;

import com.dmnkels.vacationplanner.budget.application.BudgetService;
import com.dmnkels.vacationplanner.budget.domain.BudgetSummary;
import com.dmnkels.vacationplanner.budget.domain.CostItem;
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

/** Budget einer Reise (ADR-0018): lesen = Teilnehmer; anlegen, ändern, löschen = OWNER/EDITOR. */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/budget")
public class BudgetController {

    private final BudgetService service;
    private final TripAccess access;

    public BudgetController(BudgetService service, TripAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping
    public BudgetResponse getBudget(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        List<CostItem> items = service.list(tripId);
        return BudgetResponse.from(BudgetSummary.of(items), items.stream().map(CostItemResponse::from).toList());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public CostItemResponse addCostItem(@PathVariable UUID tripId, @RequestBody @Valid CostItemRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return CostItemResponse.from(service.add(tripId, req.toCommand()));
    }

    @PutMapping("/items/{itemId}")
    public CostItemResponse replaceCostItem(@PathVariable UUID tripId, @PathVariable UUID itemId,
                                   @RequestBody @Valid CostItemRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        return CostItemResponse.from(service.update(tripId, itemId, req.toCommand()));
    }

    @DeleteMapping("/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeCostItem(@PathVariable UUID tripId, @PathVariable UUID itemId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, itemId);
    }
}
