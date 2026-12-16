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

    /** Spaltenbreiten in {@code collaboration.user_profiles} (V402). */
    static final int MAX_NAME = 200;
    static final int MAX_EMAIL = 320;

    @Transactional
    public UserProfile touch(UUID userId, String name, String preferredUsername, String email) {
        String storedEmail = email == null || email.isBlank() || email.length() > MAX_EMAIL ? null : email.trim();
        UserProfile profile = new UserProfile(userId, displayName(name, preferredUsername, email), storedEmail);
        profiles.upsert(profile);
        return profile;
    }

    @Transactional(readOnly = true)
    public Map<UUID, UserProfile> byIds(Collection<UUID> userIds) {
        Map<UUID, UserProfile> result = new HashMap<>();
        profiles.findAllByIds(userIds).forEach(p -> result.put(p.userId(), p));
        return result;
    }

    /**
     * Anzeigename aus dem Token: Name, sonst Benutzername, sonst der Teil der E-Mail vor dem @. Höchstens
     * {@value #MAX_NAME} Zeichen, sonst scheitert das Speichern und damit der App-Start (/me).
     */
    static String displayName(String name, String preferredUsername, String email) {
        if (name != null && !name.isBlank()) return cap(name.strip());
        if (preferredUsername != null && !preferredUsername.isBlank()) return cap(preferredUsername.strip());
        if (email != null && email.indexOf('@') > 0) {
            String local = email.substring(0, email.indexOf('@')).strip();
            if (!local.isEmpty()) return cap(local);
        }
        return "Unbekannt";
    }

    /** Kürzt auf {@value #MAX_NAME} Zeichen, ohne ein Zeichen aus zwei Teilen (z. B. Emoji) zu zerschneiden. */
    private static String cap(String value) {
        if (value.length() <= MAX_NAME) return value;
        int end = MAX_NAME;
        if (Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end);
    }
}
