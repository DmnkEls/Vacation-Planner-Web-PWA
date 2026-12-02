package com.dmnkels.vacationplanner.expenses.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.expenses.application.ExpenseService;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Ausgaben eines Trips (ADR-0007): lesen = Teilnehmer; buchen = OWNER/EDITOR. Zahler und
 * Beteiligte müssen Teilnehmer des Trips sein; ohne {@code payerId} zahlt der Aufrufer.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/expenses")
public class ExpenseController {

    private final ExpenseService service;
    private final TripAccess access;

    public ExpenseController(ExpenseService service, TripAccess access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse record(@PathVariable UUID tripId, @RequestBody @Valid RecordExpenseRequest req,
                                  Principal principal) {
        UUID caller = CurrentUser.id(principal);
        access.requireEdit(tripId, caller);
        UUID payer = req.payerId() == null ? caller : req.payerId();
        requireParticipant(tripId, payer);
        if (req.participants() != null) {
            req.participants().forEach(p -> requireParticipant(tripId, p));
        }
        Expense e = service.record(tripId, payer, req.amount(), req.description(), req.date(), req.participants());
        return toResponse(e);
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tripId, @PathVariable UUID expenseId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, expenseId);
    }

    @GetMapping
    public List<ExpenseResponse> list(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return service.findByTrip(tripId).stream().map(ExpenseController::toResponse).toList();
    }

    @GetMapping("/balances")
    public List<BalanceResponse> balances(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return service.balances(tripId).entrySet().stream()
                .map(en -> new BalanceResponse(en.getKey(), en.getValue()))
                .toList();
    }

    @GetMapping("/settlements")
    public List<SettlementResponse> settlements(@PathVariable UUID tripId, Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        return service.settlements(tripId).stream()
                .map(t -> new SettlementResponse(t.from(), t.to(), t.amount()))
                .toList();
    }

    private void requireParticipant(UUID tripId, UUID userId) {
        if (access.roleOf(tripId, userId).isEmpty()) {
            throw new IllegalArgumentException("Nutzer " + userId + " ist kein Teilnehmer dieses Trips.");
        }
    }

    private static ExpenseResponse toResponse(Expense e) {
        return new ExpenseResponse(e.id(), e.tripId(), e.payerId(), e.amount(), e.description(), e.date(),
                e.participants());
    }

    public record RecordExpenseRequest(
            UUID payerId,
            @NotNull @Positive @Digits(integer = 9, fraction = 2, message = "Höchstens 9 Stellen vor und 2 nach dem Komma.") BigDecimal amount,
            @Size(max = 500) String description,
            LocalDate date,
            @Size(max = 50) List<@NotNull UUID> participants) {
    }
}
