package com.dmnkels.vacationplanner.packing.infrastructure.persistence;

import com.dmnkels.vacationplanner.packing.domain.PackingShareLink;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLinkRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcPackingShareLinkRepository implements PackingShareLinkRepository {

    private final JdbcClient jdbc;

    public JdbcPackingShareLinkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(PackingShareLink link, String tokenHash) {
        jdbc.sql("""
                        INSERT INTO packing.share_links (id, trip_id, token_hash, created_by, created_at)
                        VALUES (:id, :trip, :hash, :by, :at)
                        """)
                .param("id", link.id())
                .param("trip", link.tripId())
                .param("hash", tokenHash)
                .param("by", link.createdBy())
                .param("at", OffsetDateTime.ofInstant(link.createdAt(), ZoneOffset.UTC))
                .update();
    }

    @Override
    public Optional<UUID> findActiveTripIdByTokenHash(String tokenHash) {
        return jdbc.sql("SELECT trip_id FROM packing.share_links WHERE token_hash = :h AND revoked_at IS NULL")
                .param("h", tokenHash)
                .query((rs, n) -> rs.getObject("trip_id", UUID.class))
                .optional();
    }

    @Override
    public List<PackingShareLink> findActiveByTripId(UUID tripId) {
        return jdbc.sql("""
                        SELECT id, trip_id, created_by, created_at FROM packing.share_links
                        WHERE trip_id = :t AND revoked_at IS NULL ORDER BY created_at
                        """)
                .param("t", tripId)
                .query((rs, n) -> new PackingShareLink(
                        rs.getObject("id", UUID.class),
                        rs.getObject("trip_id", UUID.class),
                        rs.getObject("created_by", UUID.class),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    @Override
    public boolean revoke(UUID tripId, UUID linkId, Instant at) {
        return jdbc.sql("""
                        UPDATE packing.share_links SET revoked_at = :at
                        WHERE id = :id AND trip_id = :t AND revoked_at IS NULL
                        """)
                .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
                .param("id", linkId)
                .param("t", tripId)
                .update() == 1;
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jdbc.sql("DELETE FROM packing.share_links WHERE trip_id = :t").param("t", tripId).update();
    }
}
