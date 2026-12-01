package com.dmnkels.vacationplanner.deadlines.infrastructure.persistence;

import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStateRepository;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** JPA-Umsetzung des State-Ports: drei schlanke Tabellen im Schema {@code deadlines}. */
@Repository
public class DeadlineStateRepositoryImpl implements DeadlineStateRepository {

    private final DeadlineDoneJpaRepository done;
    private final ReminderOffsetJpaRepository offsets;
    private final ReminderSentJpaRepository sent;
    private final Clock clock;

    public DeadlineStateRepositoryImpl(DeadlineDoneJpaRepository done, ReminderOffsetJpaRepository offsets,
                                       ReminderSentJpaRepository sent, Clock clock) {
        this.done = done;
        this.offsets = offsets;
        this.sent = sent;
        this.clock = clock;
    }

    @Override
    public Map<DeadlineRef, LocalDate> doneMarksOf(UUID tripId) {
        Map<DeadlineRef, LocalDate> marks = new LinkedHashMap<>();
        for (DeadlineDoneEntity entity : done.findByTripId(tripId)) {
            marks.put(new DeadlineRef(entity.getKind(), entity.getReferenceId()), entity.getDoneOn());
        }
        return marks;
    }

    @Override
    public void saveDone(UUID tripId, DeadlineRef ref, LocalDate doneOn, UUID userId) {
        done.save(new DeadlineDoneEntity(tripId, ref.kind(), ref.referenceId(), doneOn, userId, Instant.now(clock)));
    }

    @Override
    public void deleteDone(UUID tripId, DeadlineRef ref) {
        done.findByTripIdAndKindAndReferenceId(tripId, ref.kind(), ref.referenceId()).ifPresent(done::delete);
    }

    @Override
    public Optional<ReminderSettings> settingsOf(UUID tripId) {
        List<Integer> days = offsets.findByTripId(tripId).stream().map(ReminderOffsetEntity::getDaysBefore).toList();
        return days.isEmpty() ? Optional.empty() : Optional.of(new ReminderSettings(days));
    }

    @Override
    public void saveSettings(UUID tripId, ReminderSettings settings) {
        offsets.deleteByTripId(tripId);
        for (Integer days : settings.daysBefore()) {
            offsets.save(new ReminderOffsetEntity(tripId, days));
        }
    }

    @Override
    public boolean reminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore) {
        return sent.existsByTripIdAndKindAndReferenceIdAndDueOnAndLeadDays(tripId, ref.kind(), ref.referenceId(),
                dueOn, daysBefore);
    }

    @Override
    public void markReminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore) {
        sent.save(new ReminderSentEntity(tripId, ref.kind(), ref.referenceId(), dueOn, daysBefore, Instant.now(clock)));
    }

    @Override
    public void deleteByTrip(UUID tripId) {
        sent.deleteByTripId(tripId);
        offsets.deleteByTripId(tripId);
        done.deleteByTripId(tripId);
    }
}
