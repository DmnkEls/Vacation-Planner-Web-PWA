package com.dmnkels.vacationplanner.integrations.flights;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Tabelle {@code integrations.flight_status} (#159) über JDBC. */
@Repository
public class FlightStatusRepository {

    /** Zeilen der Tabelle; Zeiten mit Offset am Ort (in der Datenbank als ISO-Text). */
    public record Row(UUID routeId, UUID tripId, String flight, String state, boolean cancelled, boolean diverted,
                      boolean departed, boolean arrived, OffsetDateTime plannedDeparture, OffsetDateTime plannedArrival,
                      OffsetDateTime expectedDeparture, OffsetDateTime expectedArrival, String departureGate,
                      String departureTerminal, String arrivalTerminal, OffsetDateTime notifiedDeparture,
                      OffsetDateTime notifiedArrival, String notifiedState, Instant checkedAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public FlightStatusRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> findByRoutes(Collection<UUID> routeIds) {
        if (routeIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT * FROM integrations.flight_status WHERE route_id IN (:ids)",
                new MapSqlParameterSource("ids", routeIds), FlightStatusRepository::map);
    }

    public List<Row> findByTrip(UUID tripId) {
        return jdbc.query("SELECT * FROM integrations.flight_status WHERE trip_id = :trip ORDER BY planned_departure",
                new MapSqlParameterSource("trip", tripId), FlightStatusRepository::map);
    }

    public void save(Row r) {
        jdbc.update("""
                INSERT INTO integrations.flight_status (route_id, trip_id, flight, state, cancelled, diverted, departed,
                    arrived, planned_departure, planned_arrival, expected_departure, expected_arrival, departure_gate,
                    departure_terminal, arrival_terminal, notified_departure, notified_arrival, notified_state, checked_at)
                VALUES (:route, :trip, :flight, :state, :cancelled, :diverted, :departed, :arrived, :plannedDeparture,
                    :plannedArrival, :expectedDeparture, :expectedArrival, :gate, :depTerminal, :arrTerminal,
                    :notifiedDeparture, :notifiedArrival, :notifiedState, :checkedAt)
                ON CONFLICT (route_id) DO UPDATE SET trip_id = EXCLUDED.trip_id, flight = EXCLUDED.flight,
                    state = EXCLUDED.state, cancelled = EXCLUDED.cancelled, diverted = EXCLUDED.diverted,
                    departed = EXCLUDED.departed, arrived = EXCLUDED.arrived,
                    planned_departure = EXCLUDED.planned_departure, planned_arrival = EXCLUDED.planned_arrival,
                    expected_departure = EXCLUDED.expected_departure, expected_arrival = EXCLUDED.expected_arrival,
                    departure_gate = EXCLUDED.departure_gate, departure_terminal = EXCLUDED.departure_terminal,
                    arrival_terminal = EXCLUDED.arrival_terminal, notified_departure = EXCLUDED.notified_departure,
                    notified_arrival = EXCLUDED.notified_arrival, notified_state = EXCLUDED.notified_state,
                    checked_at = EXCLUDED.checked_at
                """, new MapSqlParameterSource()
                .addValue("route", r.routeId()).addValue("trip", r.tripId()).addValue("flight", r.flight())
                .addValue("state", r.state()).addValue("cancelled", r.cancelled()).addValue("diverted", r.diverted())
                .addValue("departed", r.departed()).addValue("arrived", r.arrived())
                .addValue("plannedDeparture", text(r.plannedDeparture())).addValue("plannedArrival", text(r.plannedArrival()))
                .addValue("expectedDeparture", text(r.expectedDeparture())).addValue("expectedArrival", text(r.expectedArrival()))
                .addValue("gate", r.departureGate()).addValue("depTerminal", r.departureTerminal())
                .addValue("arrTerminal", r.arrivalTerminal()).addValue("notifiedDeparture", text(r.notifiedDeparture()))
                .addValue("notifiedArrival", text(r.notifiedArrival())).addValue("notifiedState", r.notifiedState())
                .addValue("checkedAt", Timestamp.from(r.checkedAt())));
    }

    public void deleteByTrip(UUID tripId) {
        jdbc.update("DELETE FROM integrations.flight_status WHERE trip_id = :trip", new MapSqlParameterSource("trip", tripId));
    }

    /** Aufräumen: Flüge, die seit langem nicht mehr abgefragt werden, sind vorbei. */
    public int deleteCheckedBefore(Instant cutoff) {
        return jdbc.update("DELETE FROM integrations.flight_status WHERE checked_at < :cutoff",
                new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)));
    }

    private static String text(OffsetDateTime time) {
        return time == null ? null : time.toString();
    }

    private static OffsetDateTime time(ResultSet rs, String column) throws SQLException {
        String value = rs.getString(column);
        return value == null ? null : OffsetDateTime.parse(value);
    }

    private static Row map(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("route_id", UUID.class), rs.getObject("trip_id", UUID.class), rs.getString("flight"),
                rs.getString("state"), rs.getBoolean("cancelled"), rs.getBoolean("diverted"), rs.getBoolean("departed"),
                rs.getBoolean("arrived"), time(rs, "planned_departure"), time(rs, "planned_arrival"),
                time(rs, "expected_departure"), time(rs, "expected_arrival"), rs.getString("departure_gate"),
                rs.getString("departure_terminal"), rs.getString("arrival_terminal"), time(rs, "notified_departure"),
                time(rs, "notified_arrival"), rs.getString("notified_state"), rs.getTimestamp("checked_at").toInstant());
    }
}
