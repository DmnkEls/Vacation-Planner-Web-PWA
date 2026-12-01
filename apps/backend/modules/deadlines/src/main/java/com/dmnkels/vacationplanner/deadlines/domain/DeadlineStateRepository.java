package com.dmnkels.vacationplanner.deadlines.domain;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Port: was die Fristenliste sich zu einer Reise selbst merkt – Häkchen, Erinnerungs-Abstände und welche
 * Erinnerungen schon raus sind. Die Fristen selbst liegen bei den Fachmodulen und werden nicht gespeichert.
 */
public interface DeadlineStateRepository {
    /** Angehakte Fristen der Reise mit dem Tag des Häkchens; leer, wenn keins gesetzt ist. */
    Map<DeadlineRef, LocalDate> doneMarksOf(UUID tripId);

    void saveDone(UUID tripId, DeadlineRef ref, LocalDate doneOn, UUID userId);

    void deleteDone(UUID tripId, DeadlineRef ref);

    /** Abstände der Reise; leer, wenn sie noch niemand eingestellt hat (dann gilt der Standard). */
    Optional<ReminderSettings> settingsOf(UUID tripId);

    void saveSettings(UUID tripId, ReminderSettings settings);

    boolean reminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore);

    void markReminderSent(UUID tripId, DeadlineRef ref, LocalDate dueOn, int daysBefore);

    /** Wirft alles zur Reise weg (nach {@code TripDeleted}). */
    void deleteByTrip(UUID tripId);
}
