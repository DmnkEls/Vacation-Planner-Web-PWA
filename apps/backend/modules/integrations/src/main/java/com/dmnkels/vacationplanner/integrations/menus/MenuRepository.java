package com.dmnkels.vacationplanner.integrations.menus;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Tabelle {@code integrations.menu_cache} (#116) über JDBC – ohne Entität, die Hibernate prüfen müsste. */
@Repository
public class MenuRepository {

    /** Eine Zeile; {@code priceLines} als JSON. */
    public record Row(String osmId, String website, Double latitude, Double longitude, String status, String menuUrl,
                      String currency, Integer priceCount, BigDecimal priceTypical, Integer priceLevel, String priceLines,
                      Instant requestedAt, Instant checkedAt, String menuItems) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public MenuRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> findAll(Collection<String> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT * FROM integrations.menu_cache WHERE osm_id IN (:ids)", new MapSqlParameterSource("ids", ids), MenuRepository::map);
    }

    /**
     * Restaurant vormerken. {@code requested}: auf Wunsch (nachts zuerst dran); sonst automatisch (danach).
     * Schon ausgewertete Einträge bleiben stehen, es sei denn, sie sind älter als {@code staleBefore}.
     */
    public void enqueue(String osmId, String website, double lat, double lon, boolean requested, Instant now, Instant staleBefore) {
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("id", osmId).addValue("website", website).addValue("lat", lat).addValue("lon", lon)
                .addValue("req", requested ? Timestamp.from(now) : null).addValue("stale", Timestamp.from(staleBefore));
        jdbc.update("""
                INSERT INTO integrations.menu_cache (osm_id, website, latitude, longitude, status, requested_at)
                VALUES (:id, :website, :lat, :lon, 'QUEUED', :req)
                ON CONFLICT (osm_id) DO UPDATE SET
                    website = EXCLUDED.website,
                    status = CASE WHEN menu_cache.checked_at IS NULL OR menu_cache.checked_at < :stale
                                  THEN 'QUEUED' ELSE menu_cache.status END,
                    requested_at = COALESCE(EXCLUDED.requested_at, menu_cache.requested_at)
                """, p);
    }

    /** Fällige Einträge: gewünschte zuerst, dann die ältesten. */
    public List<Row> due(int limit) {
        return jdbc.query("""
                SELECT * FROM integrations.menu_cache WHERE status = 'QUEUED'
                ORDER BY requested_at IS NULL, requested_at, osm_id LIMIT :limit
                """, new MapSqlParameterSource("limit", limit), MenuRepository::map);
    }

    public void saveResult(String osmId, String status, String menuUrl, String currency, Integer count, BigDecimal typical,
                           Integer level, String lines, Instant checkedAt) {
        jdbc.update("""
                UPDATE integrations.menu_cache SET status = :status, menu_url = :url, currency = :cur, price_count = :count,
                    price_typical = :typical, price_level = :level, price_lines = :lines, checked_at = :checked, requested_at = NULL,
                    menu_items = NULL, classified_at = NULL
                WHERE osm_id = :id
                """, new MapSqlParameterSource()
                .addValue("id", osmId).addValue("status", status).addValue("url", menuUrl).addValue("cur", currency)
                .addValue("count", count).addValue("typical", typical).addValue("level", level).addValue("lines", lines)
                .addValue("checked", Timestamp.from(checkedAt)));
    }

    /** Ausgewertete Karten ohne Stufe 2 (#111) – älteste zuerst. */
    public List<Row> unclassified(int limit) {
        return jdbc.query("""
                SELECT * FROM integrations.menu_cache
                WHERE status = 'OK' AND price_lines IS NOT NULL AND classified_at IS NULL
                ORDER BY checked_at LIMIT :limit
                """, new MapSqlParameterSource("limit", limit), MenuRepository::map);
    }

    /** Ergebnis von Stufe 2; {@code items} null = Modell lieferte nichts Brauchbares (nicht erneut versuchen). */
    public void saveClassification(String osmId, String items, BigDecimal typical, Integer level, Instant at) {
        jdbc.update("""
                UPDATE integrations.menu_cache SET menu_items = :items, classified_at = :at,
                    price_typical = COALESCE(:typical, price_typical), price_level = COALESCE(:level, price_level)
                WHERE osm_id = :id
                """, new MapSqlParameterSource().addValue("id", osmId).addValue("items", items, java.sql.Types.VARCHAR)
                .addValue("typical", typical, java.sql.Types.NUMERIC).addValue("level", level, java.sql.Types.SMALLINT)
                .addValue("at", Timestamp.from(at)));
    }

    private static Row map(ResultSet rs, int n) throws SQLException {
        Timestamp req = rs.getTimestamp("requested_at");
        Timestamp checked = rs.getTimestamp("checked_at");
        return new Row(rs.getString("osm_id"), rs.getString("website"), (Double) rs.getObject("latitude"),
                (Double) rs.getObject("longitude"), rs.getString("status"), rs.getString("menu_url"), rs.getString("currency"),
                (Integer) rs.getObject("price_count"), rs.getBigDecimal("price_typical"),
                rs.getObject("price_level") == null ? null : rs.getInt("price_level"), rs.getString("price_lines"),
                req == null ? null : req.toInstant(), checked == null ? null : checked.toInstant(), rs.getString("menu_items"));
    }
}
