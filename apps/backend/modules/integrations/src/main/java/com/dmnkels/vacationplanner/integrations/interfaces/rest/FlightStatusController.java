package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.integrations.flights.FlightStatusService;
import com.dmnkels.vacationplanner.integrations.flights.FlightStatusView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** Flugstatus der Flüge einer Reise (#159): ursprüngliche und aktuelle Zeiten, Gate, Verspätung. */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/flight-status")
public class FlightStatusController {

    private final FlightStatusService service;

    public FlightStatusController(FlightStatusService service) {
        this.service = service;
    }

    @GetMapping
    public List<FlightStatusView> flightStatus(@PathVariable UUID tripId, Principal principal) {
        return service.statusOf(tripId, CurrentUser.id(principal));
    }
}
