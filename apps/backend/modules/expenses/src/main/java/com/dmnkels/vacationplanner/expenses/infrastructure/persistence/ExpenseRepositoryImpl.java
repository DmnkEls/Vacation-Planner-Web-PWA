package com.dmnkels.vacationplanner.expenses.infrastructure.persistence;

import com.dmnkels.vacationplanner.expenses.domain.Expense;
import com.dmnkels.vacationplanner.expenses.domain.ExpenseRepository;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashSet;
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

    @Override
    public java.util.Optional<Expense> findById(UUID id) {
        return jpa.findById(id).map(this::toDomain);
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jpa.deleteByTripId(tripId);
    }

    private Expense toDomain(ExpenseEntity e) {
        // sortiert: gleiche Reihenfolge bei jedem Lesen (wichtig für die Cent-Verteilung)
        List<UUID> parts = e.getParticipants().stream().sorted().toList();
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
        en.setParticipants(e.participants() == null
                ? new LinkedHashSet<>()
                : new LinkedHashSet<>(e.participants()));
        return en;
    }
}
