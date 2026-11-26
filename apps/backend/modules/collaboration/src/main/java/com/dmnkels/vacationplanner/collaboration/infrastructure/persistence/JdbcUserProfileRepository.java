package com.dmnkels.vacationplanner.collaboration.infrastructure.persistence;

import com.dmnkels.vacationplanner.collaboration.domain.UserProfile;
import com.dmnkels.vacationplanner.collaboration.domain.UserProfileRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcUserProfileRepository implements UserProfileRepository {

    private final JdbcClient jdbc;

    public JdbcUserProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void upsert(UserProfile p) {
        jdbc.sql("""
                        INSERT INTO collaboration.user_profiles (user_id, display_name, email)
                        VALUES (:id, :name, :email)
                        ON CONFLICT (user_id) DO UPDATE
                           SET display_name = EXCLUDED.display_name, email = EXCLUDED.email, updated_at = now()
                        """)
                .param("id", p.userId())
                .param("name", p.displayName())
                .param("email", p.email())
                .update();
    }

    @Override
    public List<UserProfile> findAllByIds(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT user_id, display_name, email FROM collaboration.user_profiles WHERE user_id IN (:ids)")
                .param("ids", userIds)
                .query((rs, n) -> new UserProfile(
                        rs.getObject("user_id", UUID.class), rs.getString("display_name"), rs.getString("email")))
                .list();
    }
}
