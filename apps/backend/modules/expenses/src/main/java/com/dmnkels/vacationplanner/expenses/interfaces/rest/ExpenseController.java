package com.dmnkels.vacationplanner.expenses.interfaces.rest;

import com.dmnkels.vacationplanner.expenses.application.ExpenseService;
import com.dmnkels.vacationplanner.expenses.domain.Expense;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/expenses")
public class ExpenseController {

    private final ExpenseService service;

    public ExpenseController(ExpenseService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse record(@PathVariable UUID tripId, @RequestBody @Valid RecordExpenseRequest req) {
        Expense e = service.record(tripId, req.payerId(), req.amount(), req.description(), req.date(), req.participants());
        return new ExpenseResponse(e.id(), e.tripId(), e.payerId(), e.amount(), e.description(), e.date(), e.participants());
    }

    @GetMapping
    public List<ExpenseResponse> list(@PathVariable UUID tripId) {
        return service.findByTrip(tripId).stream()
                .map(e -> new ExpenseResponse(e.id(), e.tripId(), e.payerId(), e.amount(), e.description(), e.date(), e.participants()))
                .toList();
    }

    @GetMapping("/balances")
    public Map<UUID, BigDecimal> balances(@PathVariable UUID tripId) {
        return service.balances(tripId);
    }

    public record RecordExpenseRequest(
            @NotNull UUID payerId,
            @NotNull @Positive BigDecimal amount,
            String description,
            LocalDate date,
            List<UUID> participants) {
    }
}
