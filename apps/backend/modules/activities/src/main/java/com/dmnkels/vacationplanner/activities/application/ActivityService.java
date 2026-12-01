package com.dmnkels.vacationplanner.activities.application;

import com.dmnkels.vacationplanner.activities.domain.Activity;
import com.dmnkels.vacationplanner.activities.domain.ActivityCost;
import com.dmnkels.vacationplanner.activities.domain.ActivityRepository;
import com.dmnkels.vacationplanner.activities.domain.BookingStatus;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Aktivitäten und Ausflüge je Reisetag (#23).
 *
 * <p>Jede Änderung nennt die tripId – eine Aktivität aus einer anderen Reise gilt als „nicht
 * vorhanden“ (schützt vor ID-Raten, ADR-0007). Das Datum muss im Reisezeitraum liegen.
 */
@Service
public class ActivityService {

    /** Mehr als 200 Aktivitäten pro Reise sind nicht mehr ein Plan, sondern ein Archiv. */
    static final int MAX_ACTIVITIES_PER_TRIP = 200;

    private final ActivityRepository activities;
    private final TripFacts trips;

    public ActivityService(ActivityRepository activities, TripFacts trips) {
        this.activities = activities;
        this.trips = trips;
    }

    @Transactional
    public Activity add(UUID tripId, ActivityInput in) {
        if (activities.countByTripId(tripId) >= MAX_ACTIVITIES_PER_TRIP) {
            throw new IllegalStateException("Mehr als " + MAX_ACTIVITIES_PER_TRIP
                    + " Aktivitäten passen nicht an eine Reise – lösche zuerst eine.");
        }
        checkDate(tripId, in.date());
        int position = nextPosition(tripId, in.date(), null);
        return activities.save(new Activity(UUID.randomUUID(), tripId, in.date(), in.startTime(), in.title(),
                in.category(), in.placeName(), in.latitude(), in.longitude(), priced(tripId, in),
                in.bookingStatus(), in.link(), in.notes(), position, Instant.now()));
    }

    @Transactional(readOnly = true)
    public List<Activity> list(UUID tripId) {
        return activities.findByTripId(tripId);
    }

    /** Ersetzt alle Details; Anlegezeitpunkt bleibt, die Listenfolge nur, wenn der Tag gleich bleibt. */
    @Transactional
    public Activity update(UUID tripId, UUID activityId, ActivityInput in) {
        Activity current = load(tripId, activityId);
        checkDate(tripId, in.date());
        int position = current.position();
        if (!current.date().equals(in.date())) {
            position = nextPosition(tripId, in.date(), activityId);
        }
        return activities.save(new Activity(current.id(), tripId, in.date(), in.startTime(), in.title(),
                in.category(), in.placeName(), in.latitude(), in.longitude(), priced(tripId, in),
                in.bookingStatus(), in.link(), in.notes(), position, current.createdAt()));
    }

    /**
     * Setzt die Reihenfolge eines Tages: {@code ids} sind genau die Aktivitäten dieses Tages in
     * der gewünschten Folge. Sie muss vollständig sein, sonst würde beim Rest Lücken bleiben.
     * Die Folge ordnet innerhalb des Tages: Einträge mit Uhrzeit stehen nach der Uhrzeit, Ideen
     * (ohne Uhrzeit) stehen darunter – die Reihenfolge entscheidet also vor allem unter den Ideen
     * und bei gleicher Uhrzeit.
     */
    @Transactional
    public List<Activity> reorder(UUID tripId, LocalDate date, List<UUID> ids) {
        List<Activity> day = activities.findByTripId(tripId).stream().filter(a -> a.date().equals(date)).toList();
        Set<UUID> expected = new HashSet<>();
        day.forEach(a -> expected.add(a.id()));
        List<UUID> given = new ArrayList<>();
        for (UUID id : ids) {
            if (!expected.contains(id) || !given.add(id)) {
                throw new IllegalArgumentException("Die Reihenfolge passt nicht zu den Aktivitäten dieses Tages – bitte neu laden.");
            }
        }
        if (given.size() != expected.size()) {
            throw new IllegalArgumentException("Die Reihenfolge passt nicht zu den Aktivitäten dieses Tages – bitte neu laden.");
        }
        for (int i = 0; i < given.size(); i++) {
            UUID id = given.get(i);
            Activity a = day.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            activities.save(a.atPosition(i));
        }
        // Die Antwort zeigt den Tag so, wie er danach auch geladen wird: mit Uhrzeit nach der Zeit, Ideen danach.
        return activities.findByTripId(tripId).stream().filter(a -> a.date().equals(date)).toList();
    }

    @Transactional
    public void remove(UUID tripId, UUID activityId) {
        activities.deleteById(load(tripId, activityId).id());
    }

    /**
     * Nächste freie Stelle eines Tages: hinter der höchsten dort vergebenen Position (0, wenn der Tag leer ist).
     * Die Anzahl der Einträge reicht nicht – nach dem Löschen eines mittleren Eintrags (0, 1, 2 → 0, 2) würde
     * sie eine schon vergebene Position noch einmal vergeben.
     */
    private int nextPosition(UUID tripId, LocalDate date, UUID exceptId) {
        return activities.findByTripId(tripId).stream()
                .filter(a -> a.date().equals(date) && !a.id().equals(exceptId))
                .mapToInt(Activity::position).max().orElse(-1) + 1;
    }

    /** Räumt die Aktivitäten eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        activities.deleteByTripId(tripId);
    }

    /** Datum muss im Reisezeitraum liegen (sonst 422); ohne Zeitraum gibt es keine Reisetage (409). */
    private void checkDate(UUID tripId, LocalDate date) {
        TripFact fact = trips.factOf(tripId).orElseThrow(() -> new NotFoundException("Trip nicht gefunden: " + tripId));
        if (!fact.hasPeriod()) {
            throw new IllegalStateException("Die Reise hat noch keinen Zeitraum – lege zuerst die Reisetage fest.");
        }
        if (date == null) {
            throw new IllegalArgumentException("Das Datum der Aktivität fehlt.");
        }
        if (date.isBefore(fact.startDate()) || date.isAfter(fact.endDate())) {
            throw new IllegalArgumentException("Das Datum " + date + " liegt nicht im Reisezeitraum ("
                    + fact.startDate() + " bis " + fact.endDate() + ").");
        }
    }

    /** Kosten prüfen und an die Reiserwährung binden (fehlende Währung = Reiserwährung). */
    private ActivityCost priced(UUID tripId, ActivityInput in) {
        String tripCurrency = trips.factOfOrDefault(tripId).currency();
        if (in.amount() == null) {
            return null;
        }
        return ActivityCost.of(in.amount(), in.currency(), in.exchangeRate()).inTripCurrency(tripCurrency);
    }

    private Activity load(UUID tripId, UUID activityId) {
        return activities.findById(activityId)
                .filter(a -> a.tripId().equals(tripId))
                .orElseThrow(() -> new ActivityNotFoundException(activityId));
    }
}
