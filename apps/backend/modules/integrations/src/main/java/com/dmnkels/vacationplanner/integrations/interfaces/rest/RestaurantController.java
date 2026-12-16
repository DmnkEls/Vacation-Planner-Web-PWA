package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.restaurants.RestaurantResponse;
import com.dmnkels.vacationplanner.integrations.restaurants.RestaurantService;
import com.dmnkels.vacationplanner.integrations.restaurants.RestaurantsUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Restaurants in der Nähe einer Unterkunft (#24). Aufruf nur vom Backend (ADR-0015): das Frontend fragt diesen
 * Endpunkt, Overpass sieht nur den Server. {@code radius} in Metern (100–5000, Standard 1000),
 * {@code cuisine} ein OSM-Code (z. B. {@code italian}), {@code open=true} blendet Geschlossene aus.
 */
@RestController
@RequestMapping("/api/v1/restaurants")
public class RestaurantController {

    private final RestaurantService service;

    public RestaurantController(RestaurantService service) {
        this.service = service;
    }

    @GetMapping
    public RestaurantResponse find(@RequestParam double lat,
                                   @RequestParam double lon,
                                   @RequestParam(defaultValue = "1000") int radius,
                                   @RequestParam(required = false) String cuisine,
                                   @RequestParam(required = false) Boolean open) {
        return service.find(lat, lon, radius, cuisine, open);
    }

    /** Supermärkte und kleine Läden in der Nähe (#219); {@code open=true} blendet Geschlossene aus. */
    @GetMapping("/shops")
    public RestaurantResponse shops(@RequestParam double lat,
                                    @RequestParam double lon,
                                    @RequestParam(defaultValue = "1000") int radius,
                                    @RequestParam(required = false) Boolean open) {
        return service.findShops(lat, lon, radius, open);
    }

    /** Kein Dienst und kein alter Stand: Hinweis statt Fehlerseite (ADR-0011: ProblemDetail). */
    @ExceptionHandler(RestaurantsUnavailableException.class)
    public ProblemDetail unavailable(RestaurantsUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Dienst nicht erreichbar");
        problem.setProperty("error", "restaurants_unavailable");
        return problem;
    }
}
