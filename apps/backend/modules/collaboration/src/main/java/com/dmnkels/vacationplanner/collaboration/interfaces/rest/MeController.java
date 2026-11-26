package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.ProfileService;
import com.dmnkels.vacationplanner.collaboration.domain.UserProfile;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

/** Der angemeldete Nutzer; spiegelt dabei seinen Anzeigenamen für Teilnehmerlisten. */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final ProfileService profiles;

    public MeController(ProfileService profiles) {
        this.profiles = profiles;
    }

    public record MeResponse(UUID userId, String displayName, String email) {
    }

    @GetMapping
    public MeResponse me(Principal principal) {
        UUID id = CurrentUser.id(principal);
        UserProfile p = profiles.touch(id,
                TokenClaims.claim(principal, "name"),
                TokenClaims.claim(principal, "preferred_username"),
                TokenClaims.claim(principal, "email"));
        return new MeResponse(p.userId(), p.displayName(), p.email());
    }
}
