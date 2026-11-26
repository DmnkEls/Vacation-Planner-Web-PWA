package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import com.dmnkels.vacationplanner.collaboration.domain.Invitation;
import com.dmnkels.vacationplanner.collaboration.domain.InvitationRepository;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcInvitationRepository implements InvitationRepository {

    private final JdbcClient jdbc;

    public JdbcInvitationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Invitation i) {
        jdbc.sql("""
                        INSERT INTO collaboration.invitations (token, trip_id, role, created_by, expires_at)
                        VALUES (:token, :trip, :role, :by, :exp)
                        """)
                .param("token", i.token())
                .param("trip", i.tripId())
                .param("role", i.role().name())
                .param("by", i.createdBy())
                .param("exp", i.expiresAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    @Override
    public Optional<Invitation> findByToken(String token) {
        return jdbc.sql("SELECT token, trip_id, role, created_by, expires_at FROM collaboration.invitations WHERE token = :t")
                .param("t", token)
                .query((rs, n) -> new Invitation(
                        rs.getString("token"),
                        rs.getObject("trip_id", UUID.class),
                        ParticipantRole.valueOf(rs.getString("role")),
                        rs.getObject("created_by", UUID.class),
                        rs.getObject("expires_at", OffsetDateTime.class).toInstant()))
                .optional();
    }

    @Override
    public void deleteByTripId(UUID tripId) {
        jdbc.sql("DELETE FROM collaboration.invitations WHERE trip_id = :t").param("t", tripId).update();
    }
}
