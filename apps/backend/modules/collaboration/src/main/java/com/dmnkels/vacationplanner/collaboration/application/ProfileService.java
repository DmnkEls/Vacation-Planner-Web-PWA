package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.UserProfile;
import com.dmnkels.vacationplanner.collaboration.domain.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Spiegelt Anzeigenamen aus dem Token und liefert sie für Teilnehmerlisten. */
@Service
public class ProfileService {

    private final UserProfileRepository profiles;

    public ProfileService(UserProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Transactional
    public UserProfile touch(UUID userId, String name, String preferredUsername, String email) {
        UserProfile profile = new UserProfile(userId, displayName(name, preferredUsername, email), email);
        profiles.upsert(profile);
        return profile;
    }

    @Transactional(readOnly = true)
    public Map<UUID, UserProfile> byIds(Collection<UUID> userIds) {
        Map<UUID, UserProfile> result = new HashMap<>();
        profiles.findAllByIds(userIds).forEach(p -> result.put(p.userId(), p));
        return result;
    }

    static String displayName(String name, String preferredUsername, String email) {
        if (name != null && !name.isBlank()) return name.trim();
        if (preferredUsername != null && !preferredUsername.isBlank()) return preferredUsername.trim();
        if (email != null && email.contains("@")) return email.substring(0, email.indexOf('@'));
        return "Unbekannt";
    }
}
