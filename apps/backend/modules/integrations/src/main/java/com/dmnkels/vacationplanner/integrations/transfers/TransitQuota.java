package com.dmnkels.vacationplanner.integrations.transfers;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Zähler der Fahrplanabfragen je Monat (#17), wie beim Flugstatus: harte Obergrenze für den kostenlosen Tarif. */
@Repository
public class TransitQuota {

    private final NamedParameterJdbcTemplate jdbc;

    public TransitQuota(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Zählt eine Abfrage mit; {@code false}, wenn das Limit erreicht ist (dann wird nicht abgefragt). */
    public boolean tryUse(String month, int limit) {
        if (limit <= 0) {
            return false;
        }
        return !jdbc.queryForList("""
                INSERT INTO integrations.transit_quota (month, used) VALUES (:month, 1)
                ON CONFLICT (month) DO UPDATE SET used = transit_quota.used + 1 WHERE transit_quota.used < :limit
                RETURNING used
                """, new MapSqlParameterSource().addValue("month", month).addValue("limit", limit), Integer.class).isEmpty();
    }
}
