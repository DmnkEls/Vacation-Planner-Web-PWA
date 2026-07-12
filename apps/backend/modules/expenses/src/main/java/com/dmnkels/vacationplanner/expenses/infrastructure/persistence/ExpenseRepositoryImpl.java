package com.dmnkels.vacationplanner.expenses.infrastructure.persistence;

import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.ExpenseRepository;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Repository
public class ExpenseRepositoryImpl implements ExpenseRepository {

    private final ExpenseJpaRepository jpa;

    public ExpenseRepositoryImpl(ExpenseJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Expense save(Expense e) {
        return toDomain(jpa.save(toEntity(e)));
    }

    @Override
    public List<Expense> findByTripId(UUID tripId) {
        return jpa.findByTripId(tripId).stream().map(this::toDomain).toList();
    }

    private Expense toDomain(ExpenseEntity e) {
        List<UUID> parts = e.getParticipants() == null || e.getParticipants().isBlank()
                ? List.of()
                : Arrays.stream(e.getParticipants().split(",")).map(String::trim).map(UUID::fromString).toList();
        return new Expense(e.getId(), e.getTripId(), e.getPayerId(), e.getAmount(),
                e.getDescription(), e.getDate(), parts);
    }

    private ExpenseEntity toEntity(Expense e) {
        ExpenseEntity en = new ExpenseEntity();
        en.setId(e.id());
        en.setTripId(e.tripId());
        en.setPayerId(e.payerId());
        en.setAmount(e.amount());
        en.setDescription(e.description());
        en.setDate(e.date());
        en.setParticipants(e.participants() == null ? "" : e.participants().stream()
                .map(UUID::toString).reduce((a, b) -> a + "," + b).orElse(""));
        return en;
    }
}
