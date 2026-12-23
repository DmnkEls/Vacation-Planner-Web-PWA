package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.routing.DrivingRoute;
import com.dmnkels.vacationplanner.integrations.routing.RoutingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Strecke und Fahrzeit für Autofahrten (#78): OSRM, ausweichend Valhalla, sonst Luftlinie. */
@RestController
@RequestMapping("/api/v1/driving-route")
public class RoutingController {

    private final RoutingService service;

    public RoutingController(RoutingService service) {
        this.service = service;
    }

    @GetMapping
    public DrivingRoute drivingRoute(@RequestParam double fromLat, @RequestParam double fromLon,
                                     @RequestParam double toLat, @RequestParam double toLon) {
        return service.route(fromLat, fromLon, toLat, toLon);
    }
}
