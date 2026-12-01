package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ReminderOffsetJpaRepository extends JpaRepository<ReminderOffsetEntity, ReminderOffsetKey> {
    List<ReminderOffsetEntity> findByTripId(UUID tripId);

    void deleteByTripId(UUID tripId);
}
