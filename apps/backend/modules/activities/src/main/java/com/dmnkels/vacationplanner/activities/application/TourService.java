package com.dmnkels.vacationplanner.activities.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Touren: Endpunkt und Stops in Reihenfolge zu einer Aktivität der Kategorie TOUR. Der Startpunkt ist der Ort der
 * Aktivität selbst. Gespeichert wird immer die ganze Tour, damit Umsortieren und Ändern einfach bleiben.
 */
@Service
public class TourService {

    public static final int MAX_STOPS = 20;

    /** Ein Stop: Name, optional Ort, Uhrzeit und Notiz. */
    public record Stop(String name, BigDecimal latitude, BigDecimal longitude, LocalTime time, String note) {
        public Stop {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Jeder Stop braucht einen Namen.");
            }
            name = name.trim();
            if (name.length() > 200) {
                throw new IllegalArgumentException("Der Name eines Stops darf höchstens 200 Zeichen lang sein.");
            }
            checkCoordinates(latitude, longitude);
            if (note != null && note.length() > 500) {
                throw new IllegalArgumentException("Die Notiz zu einem Stop darf höchstens 500 Zeichen lang sein.");
            }
            note = note == null || note.isBlank() ? null : note.trim();
        }
    }

    /** Die ganze Tour: Endpunkt und Stops. Eine leere Liste ist erlaubt, eine Tour ohne Stops bleibt gültig. */
    public record Tour(String endPlaceName, BigDecimal endLatitude, BigDecimal endLongitude, List<Stop> stops) {
        public Tour {
            stops = stops == null ? List.of() : List.copyOf(stops);
            if (stops.size() > MAX_STOPS) {
                throw new IllegalArgumentException("Eine Tour hat höchstens " + MAX_STOPS + " Stops.");
            }
            checkCoordinates(endLatitude, endLongitude);
            endPlaceName = endPlaceName == null || endPlaceName.isBlank() ? null : endPlaceName.trim();
        }
    }

    private final JdbcClient jdbc;

    public TourService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ersetzt die Tour einer Aktivität; {@code null} entfernt sie. */
    @Transactional
    public void save(UUID activityId, Tour tour) {
        jdbc.sql("DELETE FROM activities.tour_stop WHERE activity_id = :a").param("a", activityId).update();
        jdbc.sql("DELETE FROM activities.tour WHERE activity_id = :a").param("a", activityId).update();
        if (tour == null) {
            return;
        }
        jdbc.sql("""
                        INSERT INTO activities.tour (activity_id, end_place_name, end_latitude, end_longitude)
                        VALUES (:a, :n, :lat, :lng)
                        """)
                .param("a", activityId)
                .param("n", tour.endPlaceName())
                .param("lat", tour.endLatitude())
                .param("lng", tour.endLongitude())
                .update();
        int position = 0;
        for (Stop s : tour.stops()) {
            jdbc.sql("""
                            INSERT INTO activities.tour_stop (activity_id, position, name, latitude, longitude, stop_time, note)
                            VALUES (:a, :p, :n, :lat, :lng, :t, :note)
                            """)
                    .param("a", activityId)
                    .param("p", position++)
                    .param("n", s.name())
                    .param("lat", s.latitude())
                    .param("lng", s.longitude())
                    .param("t", s.time())
                    .param("note", s.note())
                    .update();
        }
    }

    @Transactional(readOnly = true)
    public Optional<Tour> find(UUID activityId) {
        return Optional.ofNullable(findByTrip(activityId, null).get(activityId));
    }

    /** Alle Touren einer Reise, nach Aktivität. */
    @Transactional(readOnly = true)
    public Map<UUID, Tour> findByTrip(UUID tripId) {
        return findByTrip(null, tripId);
    }

    private Map<UUID, Tour> findByTrip(UUID activityId, UUID tripId) {
        String scope = activityId != null ? " WHERE t.activity_id = :scope" : " JOIN activities.activity a ON a.id = t.activity_id WHERE a.trip_id = :scope";
        Object key = activityId != null ? activityId : tripId;
        Map<UUID, Tour> tours = new HashMap<>();
        Map<UUID, List<Stop>> stops = new HashMap<>();
        jdbc.sql("""
                        SELECT t.activity_id, t.end_place_name, t.end_latitude, t.end_longitude
                        FROM activities.tour t
                        """ + scope)
                .param("scope", key)
                .query((rs, n) -> {
                    UUID id = rs.getObject("activity_id", UUID.class);
                    tours.put(id, new Tour(rs.getString("end_place_name"),
                            rs.getBigDecimal("end_latitude"), rs.getBigDecimal("end_longitude"), List.of()));
                    return id;
                }).list();
        jdbc.sql("""
                        SELECT s.activity_id, s.name, s.latitude, s.longitude, s.stop_time, s.note
                        FROM activities.tour_stop s
                        """ + (activityId != null
                        ? " WHERE s.activity_id = :scope"
                        : " JOIN activities.activity a ON a.id = s.activity_id WHERE a.trip_id = :scope")
                        + " ORDER BY s.activity_id, s.position")
                .param("scope", key)
                .query((rs, n) -> {
                    UUID id = rs.getObject("activity_id", UUID.class);
                    stops.computeIfAbsent(id, k -> new ArrayList<>()).add(new Stop(rs.getString("name"),
                            rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                            rs.getObject("stop_time", LocalTime.class), rs.getString("note")));
                    return id;
                }).list();
        Map<UUID, Tour> result = new HashMap<>();
        for (Map.Entry<UUID, Tour> e : tours.entrySet()) {
            Tour t = e.getValue();
            result.put(e.getKey(), new Tour(t.endPlaceName(), t.endLatitude(), t.endLongitude(),
                    stops.getOrDefault(e.getKey(), List.of())));
        }
        return result;
    }

    private static void checkCoordinates(BigDecimal latitude, BigDecimal longitude) {
        if (latitude != null && (latitude.compareTo(BigDecimal.valueOf(-90)) < 0 || latitude.compareTo(BigDecimal.valueOf(90)) > 0)) {
            throw new IllegalArgumentException("Der Breitengrad muss zwischen -90 und 90 liegen.");
        }
        if (longitude != null && (longitude.compareTo(BigDecimal.valueOf(-180)) < 0 || longitude.compareTo(BigDecimal.valueOf(180)) > 0)) {
            throw new IllegalArgumentException("Der Längengrad muss zwischen -180 und 180 liegen.");
        }
    }
}
