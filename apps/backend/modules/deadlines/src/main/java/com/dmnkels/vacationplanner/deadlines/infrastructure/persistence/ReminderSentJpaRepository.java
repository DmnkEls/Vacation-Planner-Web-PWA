package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.UUID;

interface ReminderSentJpaRepository extends JpaRepository<ReminderSentEntity, ReminderSentKey> {
    boolean existsByTripIdAndKindAndReferenceIdAndDueOnAndLeadDays(UUID tripId, String kind, UUID referenceId,
                                                                      LocalDate dueOn, int daysBefore);

    void deleteByTripId(UUID tripId);
}
