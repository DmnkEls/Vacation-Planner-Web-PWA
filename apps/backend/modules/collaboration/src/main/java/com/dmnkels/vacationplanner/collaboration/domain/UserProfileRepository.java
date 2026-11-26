package com.dmnkels.vacationplanner.collaboration.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface UserProfileRepository {
    void upsert(UserProfile profile);

    List<UserProfile> findAllByIds(Collection<UUID> userIds);
}
