package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LeaveEntryJpaRepository extends JpaRepository<LeaveEntryEntity, UUID> {

    Optional<LeaveEntryEntity> findByUserIdAndDate(UUID userId, LocalDate date);

    Optional<LeaveEntryEntity> findByIdAndUserId(UUID id, UUID userId);

    List<LeaveEntryEntity> findByUserIdAndDateBetweenOrderByDateAsc(UUID userId, LocalDate from, LocalDate to);
}
