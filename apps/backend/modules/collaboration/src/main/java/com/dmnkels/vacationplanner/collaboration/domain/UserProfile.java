package com.dmnkels.vacationplanner.collaboration.domain;

import java.util.UUID;

/** Anzeigename eines Nutzers, aus dem Keycloak-Token gespiegelt (das Backend hat sonst keine Nutzerdaten). */
public record UserProfile(UUID userId, String displayName, String email) {
}
