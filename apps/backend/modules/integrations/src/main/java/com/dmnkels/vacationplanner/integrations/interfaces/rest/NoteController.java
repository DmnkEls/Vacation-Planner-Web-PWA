package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.notes.PackingSuggestions;
import com.dmnkels.vacationplanner.integrations.notes.SightProfiles;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Nachtaufträge für das Sprachmodell (#108): Steckbriefe für Orte (#112) und Packvorschläge (#115). Vormerken geht
 * jederzeit, Ergebnisse gibt es ab dem nächsten Morgen.
 */
@RestController
@RequestMapping("/api/v1")
public class NoteController {

    private final SightProfiles sights;
    private final PackingSuggestions packing;

    public NoteController(SightProfiles sights, PackingSuggestions packing) {
        this.sights = sights;
        this.packing = packing;
    }

    @GetMapping("/sight-profiles")
    public List<SightProfiles.SightProfile> sightProfiles(@RequestParam(name = "id", required = false) List<String> ids) {
        return ids == null ? List.of() : sights.find(ids);
    }

    @PostMapping("/sight-profiles")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestSightProfiles(@RequestBody List<SightProfiles.SightProfileRequest> requests) {
        sights.request(requests);
    }

    @PostMapping("/packing-suggestions")
    public PackingSuggestions.PackingResult packingSuggestions(@RequestBody PackingSuggestions.PackingRequest request) {
        return packing.request(request);
    }
}
