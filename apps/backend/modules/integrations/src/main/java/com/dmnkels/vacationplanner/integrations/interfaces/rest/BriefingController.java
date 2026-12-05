package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.briefing.Briefing;
import com.dmnkels.vacationplanner.integrations.briefing.BriefingService;
import com.dmnkels.vacationplanner.integrations.briefing.BriefingUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reise-Briefing (#118): `GET /api/v1/briefing?lat=&lon=` → Land, feste Länderdaten und Wikivoyage-Abschnitte;
 * 204, wenn der Punkt in keinem Land liegt; 503, wenn sich das Land nicht bestimmen lässt.
 */
@RestController
@RequestMapping("/api/v1/briefing")
public class BriefingController {

    private final BriefingService service;

    public BriefingController(BriefingService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<Briefing> briefing(@RequestParam double lat, @RequestParam double lon) {
        return service.briefing(lat, lon).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @ExceptionHandler(BriefingUnavailableException.class)
    public ProblemDetail unavailable(BriefingUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "briefing_unavailable");
        return problem;
    }
}
