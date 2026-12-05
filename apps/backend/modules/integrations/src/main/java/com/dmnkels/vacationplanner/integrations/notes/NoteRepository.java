package com.dmnkels.vacationplanner.integrations.notes;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Tabelle {@code integrations.llm_note} (#108) über JDBC. */
@Repository
public class NoteRepository {

    public record Row(String kind, String subject, String input, String status, String result, Instant requestedAt,
                      Instant madeAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public NoteRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> find(String kind, Collection<String> subjects) {
        if (subjects.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT * FROM integrations.llm_note WHERE kind = :kind AND subject IN (:subjects)",
                new MapSqlParameterSource().addValue("kind", kind).addValue("subjects", subjects), NoteRepository::map);
    }

    /**
     * Auftrag anlegen. Ein vorhandenes Ergebnis bleibt, bis es älter als {@code staleBefore} ist; dann geht der
     * Auftrag mit der neuen Eingabe erneut in die Warteschlange.
     */
    public void enqueue(String kind, String subject, String input, Instant now, Instant staleBefore) {
        jdbc.update("""
                INSERT INTO integrations.llm_note (kind, subject, input, status, requested_at)
                VALUES (:kind, :subject, :input, 'QUEUED', :now)
                ON CONFLICT (kind, subject) DO UPDATE SET
                    input = CASE WHEN llm_note.made_at IS NULL OR llm_note.made_at < :stale THEN EXCLUDED.input ELSE llm_note.input END,
                    status = CASE WHEN llm_note.made_at IS NULL OR llm_note.made_at < :stale THEN 'QUEUED' ELSE llm_note.status END
                """, new MapSqlParameterSource().addValue("kind", kind).addValue("subject", subject).addValue("input", input)
                .addValue("now", Timestamp.from(now)).addValue("stale", Timestamp.from(staleBefore)));
    }

    /** Offene Aufträge, älteste zuerst. */
    public List<Row> due(int limit) {
        return jdbc.query("SELECT * FROM integrations.llm_note WHERE status = 'QUEUED' ORDER BY requested_at LIMIT :limit",
                new MapSqlParameterSource("limit", limit), NoteRepository::map);
    }

    public void save(String kind, String subject, String status, String result, Instant at) {
        jdbc.update("""
                UPDATE integrations.llm_note SET status = :status, result = :result, made_at = :at
                WHERE kind = :kind AND subject = :subject
                """, new MapSqlParameterSource().addValue("kind", kind).addValue("subject", subject)
                .addValue("status", status).addValue("result", result, Types.VARCHAR).addValue("at", Timestamp.from(at)));
    }

    private static Row map(ResultSet rs, int n) throws SQLException {
        Timestamp made = rs.getTimestamp("made_at");
        return new Row(rs.getString("kind"), rs.getString("subject"), rs.getString("input"), rs.getString("status"),
                rs.getString("result"), rs.getTimestamp("requested_at").toInstant(), made == null ? null : made.toInstant());
    }
}
