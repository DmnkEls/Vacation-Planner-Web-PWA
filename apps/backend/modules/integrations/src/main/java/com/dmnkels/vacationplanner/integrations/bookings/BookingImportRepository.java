package com.dmnkels.vacationplanner.integrations.bookings;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tabellen {@code integrations.booking_import} und {@code booking_review} (#114) über JDBC. */
@Repository
public class BookingImportRepository {

    public record Job(UUID id, UUID userId, UUID tripId, String status, String fileName, String mediaType,
                      String sharedText, String text, String source, String draft, String result, String message,
                      Instant createdAt, Instant finishedAt) {
    }

    public record Review(String kind, UUID itemId, UUID tripId, UUID importId, String source, String summary,
                         Instant createdAt) {
    }

    private static final String JOB_COLUMNS = "id, user_id, trip_id, status, file_name, media_type, shared_text, text, "
            + "source, draft, result, message, created_at, finished_at";

    private final NamedParameterJdbcTemplate jdbc;

    public BookingImportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID id, UUID userId, UUID tripId, String fileName, String mediaType, byte[] content,
                       String sharedText, Instant at) {
        jdbc.update("""
                INSERT INTO integrations.booking_import (id, user_id, trip_id, status, file_name, media_type, content,
                    shared_text, created_at)
                VALUES (:id, :user, :trip, 'QUEUED', :file, :media, :content, :text, :at)
                """, new MapSqlParameterSource().addValue("id", id).addValue("user", userId).addValue("trip", tripId)
                .addValue("file", fileName, Types.VARCHAR).addValue("media", mediaType, Types.VARCHAR)
                .addValue("content", content, Types.BINARY).addValue("text", sharedText, Types.VARCHAR)
                .addValue("at", Timestamp.from(at)));
    }

    public List<Job> queued(int limit) {
        return jdbc.query("SELECT " + JOB_COLUMNS + " FROM integrations.booking_import WHERE status = 'QUEUED' "
                + "ORDER BY created_at LIMIT :limit", new MapSqlParameterSource("limit", limit), BookingImportRepository::job);
    }

    public Optional<byte[]> content(UUID id) {
        List<byte[]> rows = jdbc.query("SELECT content FROM integrations.booking_import WHERE id = :id",
                new MapSqlParameterSource("id", id), (rs, n) -> rs.getBytes("content"));
        return rows.isEmpty() ? Optional.empty() : Optional.ofNullable(rows.get(0));
    }

    public Optional<Job> find(UUID id) {
        return jdbc.query("SELECT " + JOB_COLUMNS + " FROM integrations.booking_import WHERE id = :id",
                new MapSqlParameterSource("id", id), BookingImportRepository::job).stream().findFirst();
    }

    public List<Job> recentOf(UUID userId, int limit) {
        return jdbc.query("SELECT " + JOB_COLUMNS + " FROM integrations.booking_import WHERE user_id = :user "
                        + "ORDER BY created_at DESC LIMIT :limit",
                new MapSqlParameterSource().addValue("user", userId).addValue("limit", limit), BookingImportRepository::job);
    }

    /** Ergebnis speichern; die Datei wird dabei gelöscht. */
    public void finish(UUID id, UUID tripId, String status, String text, String source, String draft, String result,
                       String message, Instant at) {
        jdbc.update("""
                UPDATE integrations.booking_import SET trip_id = :trip, status = :status, text = :text, source = :source,
                    draft = :draft, result = :result, message = :message, finished_at = :at, content = NULL
                WHERE id = :id
                """, new MapSqlParameterSource().addValue("id", id).addValue("trip", tripId)
                .addValue("status", status).addValue("text", text, Types.VARCHAR).addValue("source", source, Types.VARCHAR)
                .addValue("draft", draft, Types.VARCHAR).addValue("result", result, Types.VARCHAR)
                .addValue("message", message == null || message.length() <= 500 ? message : message.substring(0, 500),
                        Types.VARCHAR).addValue("at", Timestamp.from(at)));
    }

    /** Wartende Aufträge einer gelöschten Reise beenden, damit sie nicht verwaist liegen bleiben (#191). */
    /** Der Auftrag wird gerade ausgewertet (Status „in Arbeit“); nur wer noch wartet, wird übernommen. */
    public int markInProgress(UUID id) {
        return jdbc.update("UPDATE integrations.booking_import SET status = 'IN_PROGRESS' WHERE id = :id AND status = 'QUEUED'",
                new MapSqlParameterSource("id", id));
    }

    /**
     * Aufträge, die beim letzten Lauf mitten in der Auswertung unterbrochen wurden (z. B. Neustart), wieder einreihen.
     * Nur aufrufen, solange keine Auswertung läuft.
     */
    public int requeueInProgress() {
        return jdbc.update("UPDATE integrations.booking_import SET status = 'QUEUED' WHERE status = 'IN_PROGRESS'",
                new MapSqlParameterSource());
    }

    /** Der Auftrag wird gerade ausgewertet (Status „in Arbeit“); nur wer noch wartet, wird übernommen. */
    public int markInProgress(UUID id) {
        return jdbc.update("UPDATE integrations.booking_import SET status = 'IN_PROGRESS' WHERE id = :id AND status = 'QUEUED'",
                new MapSqlParameterSource("id", id));
    }

    /**
     * Aufträge, die beim letzten Lauf mitten in der Auswertung unterbrochen wurden (z. B. Neustart), wieder einreihen.
     * Nur aufrufen, solange keine Auswertung läuft.
     */
    public int requeueInProgress() {
        return jdbc.update("UPDATE integrations.booking_import SET status = 'QUEUED' WHERE status = 'IN_PROGRESS'",
                new MapSqlParameterSource());
    }

    /** Gescheiterten Import erneut einreihen (#190): der gelesene Text wird zum Eingabetext, die Datei ist schon gelöscht. */
    public int requeue(UUID id) {
        return jdbc.update("""
                UPDATE integrations.booking_import SET status = 'QUEUED', shared_text = text, media_type = NULL,
                    draft = NULL, result = NULL, message = NULL, finished_at = NULL
                WHERE id = :id AND status = 'FAILED' AND text IS NOT NULL
                """, new MapSqlParameterSource("id", id));
    }

    public int cancelQueuedForTrip(UUID tripId, Instant at) {
        return jdbc.update("""
                UPDATE integrations.booking_import SET status = 'FAILED', message = :message, finished_at = :at, content = NULL
                WHERE trip_id = :trip AND status = 'QUEUED'
                """, new MapSqlParameterSource().addValue("trip", tripId)
                .addValue("message", "Die Reise wurde gelöscht, bevor der Import fertig war.")
                .addValue("at", Timestamp.from(at)));
    }

    /** Alte Aufträge samt erkanntem Text nach einem halben Jahr löschen. */
    public int deleteOlderThan(Instant before) {
        return jdbc.update("DELETE FROM integrations.booking_import WHERE created_at < :before",
                new MapSqlParameterSource("before", Timestamp.from(before)));
    }

    public void addReview(Review r) {
        jdbc.update("""
                INSERT INTO integrations.booking_review (kind, item_id, trip_id, import_id, source, summary, created_at)
                VALUES (:kind, :item, :trip, :import, :source, :summary, :at) ON CONFLICT (kind, item_id) DO NOTHING
                """, new MapSqlParameterSource().addValue("kind", r.kind()).addValue("item", r.itemId())
                .addValue("trip", r.tripId()).addValue("import", r.importId()).addValue("source", r.source())
                .addValue("summary", r.summary()).addValue("at", Timestamp.from(r.createdAt())));
    }

    public List<Review> reviewsOf(UUID tripId) {
        return jdbc.query("SELECT * FROM integrations.booking_review WHERE trip_id = :trip ORDER BY created_at",
                new MapSqlParameterSource("trip", tripId), (rs, n) -> new Review(rs.getString("kind"),
                        rs.getObject("item_id", UUID.class), rs.getObject("trip_id", UUID.class),
                        rs.getObject("import_id", UUID.class), rs.getString("source"), rs.getString("summary"),
                        rs.getTimestamp("created_at").toInstant()));
    }

    public boolean removeReview(UUID tripId, String kind, UUID itemId) {
        return jdbc.update("DELETE FROM integrations.booking_review WHERE trip_id = :trip AND kind = :kind AND item_id = :item",
                new MapSqlParameterSource().addValue("trip", tripId).addValue("kind", kind).addValue("item", itemId)) > 0;
    }

    private static Job job(ResultSet rs, int n) throws SQLException {
        Timestamp finished = rs.getTimestamp("finished_at");
        return new Job(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getObject("trip_id", UUID.class), rs.getString("status"), rs.getString("file_name"),
                rs.getString("media_type"), rs.getString("shared_text"), rs.getString("text"), rs.getString("source"),
                rs.getString("draft"), rs.getString("result"), rs.getString("message"),
                rs.getTimestamp("created_at").toInstant(), finished == null ? null : finished.toInstant());
    }
}
