package com.dmnkels.vacationplanner.notifications.domain;

import java.util.UUID;

/**
 * Schalter „Push für diese Reise“ je Nutzer (#28). Ohne Eintrag gilt: an. Betrachten dürfen und schalten dürfen
 * alle Teilnehmer – es ist eine persönliche Einstellung, keine Reise-Einstellung.
 */
public interface PushSettingsRepository {

    boolean isEnabled(UUID tripId, UUID userId);

    void set(UUID tripId, UUID userId, boolean enabled);
}
