package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.security.Principal;

/** Liest optionale Profil-Claims aus dem JWT (null, wenn nicht vorhanden). */
final class TokenClaims {

    private TokenClaims() {
    }

    static String claim(Principal principal, String name) {
        if (principal instanceof JwtAuthenticationToken token) {
            return token.getToken().getClaimAsString(name);
        }
        return null;
    }
}
