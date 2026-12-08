package com.dmnkels.vacationplanner.integrations.flights;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Zähler der Abfragen je Monat (#159): eine harte Obergrenze für den kostenlosen Tarif des Anbieters. */
@Repository
public class FlightQuota {

    private final NamedParameterJdbcTemplate jdbc;

    public FlightQuota(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Zählt eine Abfrage mit, wenn der Monat noch Platz hat – in einer Anweisung, damit zwei Abfragen gleichzeitig die
     * Grenze nicht überschreiten. {@code false}, wenn das Limit erreicht ist (dann wird nicht abgefragt).
     */
    public boolean tryUse(String month, int limit) {
        if (limit <= 0) {
            return false;
        }
        return !jdbc.queryForList("""
                INSERT INTO integrations.flight_quota (month, used) VALUES (:month, 1)
                ON CONFLICT (month) DO UPDATE SET used = flight_quota.used + 1 WHERE flight_quota.used < :limit
                RETURNING used
                """, new MapSqlParameterSource().addValue("month", month).addValue("limit", limit), Integer.class).isEmpty();
    }

    public int used(String month) {
        return jdbc.queryForList("SELECT used FROM integrations.flight_quota WHERE month = :month",
                new MapSqlParameterSource("month", month), Integer.class).stream().findFirst().orElse(0);
    }
}
