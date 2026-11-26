package com.dmnkels.vacationplanner.expenses.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExpenseJpaRepository extends JpaRepository<ExpenseEntity, UUID> {

    List<ExpenseEntity> findByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
