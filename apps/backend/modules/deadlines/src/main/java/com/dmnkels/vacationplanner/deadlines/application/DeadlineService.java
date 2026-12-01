package com.dmnkels.vacationplanner.deadlines.application;

import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.common.security.TripRole;
import com.dmnkels.vacationplanner.deadlines.domain.Deadline;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineNotFoundException;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineOverview.TripDeadlinesGroup;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStatus;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineRef;
import com.dmnkels.vacationplanner.deadlines.domain.DeadlineStateRepository;
import com.dmnkels.vacationplanner.deadlines.domain.Deadlines;
import com.dmnkels.vacationplanner.deadlines.domain.ReminderSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Fristenliste (#22): sammelt bei jedem Lesen die Fristen aller Fachmodule ein, legt Häkchen und Stände dazu und
 * führt die Erinnerungs-Abstände je Reise. Ändert sich die Quelle – Zahlungsdatum, Buchung, Flug – ändert sich die
 * Frist mit, weil nichts kopiert wird.
 */
@Service
public class DeadlineService {

    private final List<TripDeadlines> sources;
    private final DeadlineStateRepository state;
    private final TripAccess access;
    private final TripFacts trips;
    private final Clock clock;

    public DeadlineService(List<TripDeadlines> sources, DeadlineStateRepository state, TripAccess access,
                           TripFacts trips, Clock clock) {
        this.sources = sources;
        this.state = state;
        this.access = access;
        this.trips = trips;
        this.clock = clock;
    }

    /** Liste einer Reise – lesen darf jeder Teilnehmer. */
    @Transactional(readOnly = true)
    public Deadlines list(UUID tripId, UUID userId) {
        access.requireView(tripId, userId);
        return listFor(tripId);
    }

    /**
     * Fristen aller Reisen, an denen der Nutzer teilnimmt, nach Reise gebündelt – für die Übersicht auf der
     * Startseite. Die Reise mit der frühesten nicht erledigten Frist steht vorne; Reisen ohne Fristen fehlen.
     */
    @Transactional(readOnly = true)
    public DeadlineOverview listAll(UUID userId) {
        LocalDate today = today();
        List<TripDeadlinesGroup> groups = new ArrayList<>();
        for (UUID tripId : access.tripIdsOf(userId)) {
            if (trips.factOf(tripId).isEmpty()) {
                continue;
            }
            List<Deadline> deadlines = listFor(tripId).deadlines();
            if (deadlines.isEmpty()) {
                continue;
            }
            boolean editable = access.roleOf(tripId, userId).map(TripRole::canEdit).orElse(false);
            groups.add(new TripDeadlinesGroup(tripId, editable, deadlines));
        }
        groups.sort(Comparator.comparing(DeadlineService::earliestOpen));
        return new DeadlineOverview(today, groups);
    }

    /** Früheste nicht erledigte Frist einer Gruppe; ohne eine ganz hinten (erledigte Reisen stehen zuletzt). */
    private static LocalDate earliestOpen(TripDeadlinesGroup group) {
        return group.deadlines().stream()
                .filter(d -> d.status() != DeadlineStatus.DONE)
                .map(Deadline::dueOn)
                .min(Comparator.naturalOrder())
                .orElse(LocalDate.MAX);
    }

    /** Häkchen setzen oder nehmen; wer die Frist selbst erledigt (Fachmodul), kann hier nicht eingreifen. */
    @Transactional
    public Deadlines setDone(UUID tripId, DeadlineRef ref, boolean done, UUID userId) {
        access.requireEdit(tripId, userId);
        TripDeadlines.TripDeadline source = find(tripId, ref);
        if (source.doneOn() != null) {
            throw new IllegalArgumentException(
                    "Diese Frist wird vom Fachmodul selbst als erledigt geführt – dort erledigen, nicht hier.");
        }
        if (done) {
            state.saveDone(tripId, ref, today(), userId);
        } else {
            state.deleteDone(tripId, ref);
        }
        return listFor(tripId);
    }

    /** Erinnerungs-Abstände der Reise einstellen; ändern dürfen OWNER und EDITOR. */
    @Transactional
    public Deadlines updateSettings(UUID tripId, ReminderSettings settings, UUID userId) {
        access.requireEdit(tripId, userId);
        state.saveSettings(tripId, settings);
        return listFor(tripId);
    }

    /** Nach {@code TripDeleted}: Häkchen, Abstände und Erinnerungs-Buchhaltung der Reise entsorgen. */
    @Transactional
    public void removeTrip(UUID tripId) {
        state.deleteByTrip(tripId);
    }

    /** Die Liste ohne Rechteprüfung – für den Erinnerungslauf über alle Reisen. */
    @Transactional(readOnly = true)
    public Deadlines listFor(UUID tripId) {
        LocalDate today = today();
        Map<DeadlineRef, LocalDate> marks = state.doneMarksOf(tripId);
        List<Deadline> deadlines = new ArrayList<>();
        for (TripDeadlines source : sources) {
            for (TripDeadlines.TripDeadline deadline : source.deadlinesOf(tripId)) {
                DeadlineRef ref = new DeadlineRef(deadline.kind(), deadline.referenceId());
                deadlines.add(Deadline.of(tripId, deadline, today, marks.get(ref)));
            }
        }
        deadlines.sort(ORDER);
        List<Integer> days = state.settingsOf(tripId).orElse(ReminderSettings.DEFAULT).daysBefore();
        return new Deadlines(today, days, deadlines);
    }

    private TripDeadlines.TripDeadline find(UUID tripId, DeadlineRef ref) {
        for (TripDeadlines source : sources) {
            for (TripDeadlines.TripDeadline deadline : source.deadlinesOf(tripId)) {
                if (ref.kind().equals(deadline.kind()) && ref.referenceId().equals(deadline.referenceId())) {
                    return deadline;
                }
            }
        }
        throw new DeadlineNotFoundException(ref);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Nach Datum, bei gleichem Tag alphabetisch; Erledigte bleiben an ihrem Platz in der Zeitlinie. */
    private static final Comparator<Deadline> ORDER = Comparator.comparing(Deadline::dueOn)
            .thenComparing(Deadline::title)
            .thenComparing(d -> d.kind() + ":" + d.referenceId());

    /** Tage zwischen heute und der Frist (negativ, wenn sie vorbei ist) – für Erinnerungen und Anzeigen. */
    public static long daysUntil(LocalDate today, LocalDate dueOn) {
        return ChronoUnit.DAYS.between(today, dueOn);
    }
}
