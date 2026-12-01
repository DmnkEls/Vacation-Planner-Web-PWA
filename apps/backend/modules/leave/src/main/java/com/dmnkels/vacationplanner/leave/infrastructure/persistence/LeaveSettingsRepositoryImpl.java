package com.dmnkels.vacationplanner.leave.infrastructure.persistence;

import com.dmnkels.vacationplanner.leave.domain.LeaveSettings;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettingsRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** Bewahrt die Einstellungen je Person und Jahr; Arbeitswoche als ISO-Wochentage, Region klein gespeichert. */
@Repository
@Transactional
public class LeaveSettingsRepositoryImpl implements LeaveSettingsRepository {

    private final LeaveSettingsJpaRepository jpa;

    public LeaveSettingsRepositoryImpl(LeaveSettingsJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<LeaveSettings> find(UUID userId, int year) {
        return jpa.findById(new LeaveSettingsEntity.Key(userId, year)).map(LeaveSettingsRepositoryImpl::toDomain);
    }

    @Override
    public void save(LeaveSettings settings) {
        jpa.save(new LeaveSettingsEntity(settings.userId(), settings.year(), settings.allowanceDays(),
                settings.workingDays().stream().map(d -> String.valueOf(d.getValue())).sorted()
                        .collect(Collectors.joining(",")),
                settings.subdivision()));
    }

    private static LeaveSettings toDomain(LeaveSettingsEntity entity) {
        return new LeaveSettings(entity.getUserId(), entity.getYear(), entity.getAllowanceDays(),
                parseWorkingDays(entity.getWorkingDays()), entity.getSubdivision());
    }

    private static java.util.Set<DayOfWeek> parseWorkingDays(String stored) {
        java.util.Set<DayOfWeek> days = java.util.EnumSet.noneOf(DayOfWeek.class);
        for (String part : stored.split(",")) {
            if (!part.isBlank()) {
                days.add(DayOfWeek.of(Integer.parseInt(part.strip())));
            }
        }
        return days;
    }
}
