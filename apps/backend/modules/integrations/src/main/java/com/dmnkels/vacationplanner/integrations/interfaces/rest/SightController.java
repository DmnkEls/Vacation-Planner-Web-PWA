package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.restaurants.RestaurantService;
import com.dmnkels.vacationplanner.integrations.restaurants.RestaurantsUnavailableException;
import com.dmnkels.vacationplanner.integrations.restaurants.SightResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Orte für Aktivitäten im Umkreis (#109): Museen, Aussichtspunkte, Parks, Strände, Tempel … aus OpenStreetMap,
 * nur vom Backend abgefragt (ADR-0015). {@code radius} in Metern (100–5000, Standard 2000); {@code category}
 * beliebig oft; {@code setting=indoor|outdoor}; {@code open}, {@code free}, {@code wheelchair} als {@code true};
 * {@code sort=distance|known}.
 */
@RestController
@RequestMapping("/api/v1/sights")
public class SightController {

    private final RestaurantService service;

    public SightController(RestaurantService service) {
        this.service = service;
    }

    @GetMapping
    public SightResponse findSights(@RequestParam double lat,
                                    @RequestParam double lon,
                                    @RequestParam(defaultValue = "2000") int radius,
                                    @RequestParam(required = false) List<String> category,
                                    @RequestParam(required = false) Boolean open,
                                    @RequestParam(required = false) Boolean free,
                                    @RequestParam(required = false) Boolean wheelchair,
                                    @RequestParam(required = false) String setting,
                                    @RequestParam(required = false) String sort) {
        return service.findSights(lat, lon, radius,
                new RestaurantService.SightFilter(category, open, free, wheelchair, setting, sort));
    }

    @ExceptionHandler(RestaurantsUnavailableException.class)
    public ProblemDetail unavailable(RestaurantsUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "sights_unavailable");
        return problem;
    }
}
