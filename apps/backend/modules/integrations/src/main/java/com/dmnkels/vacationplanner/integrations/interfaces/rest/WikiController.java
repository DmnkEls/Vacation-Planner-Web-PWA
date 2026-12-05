package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.wiki.WikiService;
import com.dmnkels.vacationplanner.integrations.wiki.WikiSummary;
import com.dmnkels.vacationplanner.integrations.wiki.WikiUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Wikipedia-Auszug zu einem Ort (#117): `GET /api/v1/wiki-summary?wikidata=Q123` → 200 mit Auszug, 204 ohne
 * deutschen oder englischen Artikel, 422 bei ungültiger Kennung, 503 wenn Wikipedia nicht antwortet.
 */
@RestController
@RequestMapping("/api/v1/wiki-summary")
public class WikiController {

    private final WikiService service;

    public WikiController(WikiService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<WikiSummary> summary(@RequestParam String wikidata) {
        return service.summary(wikidata).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @ExceptionHandler(WikiUnavailableException.class)
    public ProblemDetail unavailable(WikiUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "wiki_unavailable");
        return problem;
    }
}
