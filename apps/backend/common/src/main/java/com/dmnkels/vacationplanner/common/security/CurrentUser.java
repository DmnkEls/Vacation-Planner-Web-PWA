package com.dmnkels.vacationplanner.common.security;

import com.dmnkels.vacationplanner.common.error.UnauthenticatedException;

import java.security.Principal;
import java.util.UUID;

/** Liest die Nutzer-ID (Keycloak {@code sub}, eine UUID) aus dem authentifizierten Principal. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static UUID id(Principal principal) {
        if (principal == null || principal.getName() == null) {
            throw new UnauthenticatedException("Nicht angemeldet.");
        }
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException e) {
            throw new UnauthenticatedException("Token enthält keine gültige Nutzer-ID (sub).");
        }
    }
}
