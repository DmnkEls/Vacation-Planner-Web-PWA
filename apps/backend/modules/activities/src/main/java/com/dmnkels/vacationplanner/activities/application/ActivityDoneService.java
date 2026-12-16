package com.dmnkels.vacationplanner.activities.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * „Erledigt“ je Aktivität für die Heute-Ansicht (#222, Teil 2). Der Stand gilt für alle Reisenden gemeinsam: Wer
 * einen Stopp abhakt, sieht die andere Person sofort dasselbe.
 */
@Service
public class ActivityDoneService {

    private final JdbcClient jdbc;
    private final ActivityService activities;

    public ActivityDoneService(JdbcClient jdbc, ActivityService activities) {
        this.jdbc = jdbc;
        this.activities = activities;
    }

    @Transactional(readOnly = true)
    public Set<UUID> doneIds(UUID tripId) {
        return Set.copyOf(jdbc.sql("SELECT activity_id FROM activities.done_marks WHERE trip_id = :t")
                .param("t", tripId)
                .query((rs, n) -> rs.getObject("activity_id", UUID.class))
                .list());
    }

    /** Nur Aktivitäten dieser Reise lassen sich abhaken; eine fremde Id wirkt wie „nicht gefunden“. */
    @Transactional
    public void setDone(UUID tripId, UUID activityId, UUID userId, boolean done) {
        boolean known = activities.list(tripId).stream().anyMatch(a -> a.id().equals(activityId));
        if (!known) {
            throw new ActivityNotFoundException(activityId);
        }
        if (done) {
            jdbc.sql("""
                            INSERT INTO activities.done_marks (activity_id, trip_id, done_by, done_at)
                            VALUES (:a, :t, :u, :at)
                            ON CONFLICT (activity_id) DO NOTHING
                            """)
                    .param("a", activityId)
                    .param("t", tripId)
                    .param("u", userId)
                    .param("at", OffsetDateTime.now())
                    .update();
        } else {
            jdbc.sql("DELETE FROM activities.done_marks WHERE activity_id = :a AND trip_id = :t")
                    .param("a", activityId)
                    .param("t", tripId)
                    .update();
        }
    }

    @Transactional
    public void deleteByTrip(UUID tripId) {
        jdbc.sql("DELETE FROM activities.done_marks WHERE trip_id = :t").param("t", tripId).update();
    }
}
