package com.dmnkels.vacationplanner.itinerary.interfaces.rest;

import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.itinerary.application.ItineraryService;
import com.dmnkels.vacationplanner.itinerary.domain.Airport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Flughafen-Verzeichnis (#21, ADR-0015): löst einen IATA-Code zu Name, Stadt und Koordinaten auf,
 * damit das Formular den Flughafen schon beim Eintippen zeigen kann. Kein Trip-Bezug – das
 * Verzeichnis ist öffentliche, gemeinfreie Daten (OurAirports). Unbekannte Codes → 404.
 */
@RestController
@RequestMapping("/api/v1/airports")
public class AirportController {

    private final ItineraryService service;

    public AirportController(ItineraryService service) {
        this.service = service;
    }

    @GetMapping("/{code}")
    public AirportResponse findAirport(@PathVariable String code) {
        Airport airport = service.findAirport(code)
                .orElseThrow(() -> new NotFoundException("Flughafen nicht im Verzeichnis: " + code));
        return new AirportResponse(airport.iata(), airport.name(), airport.city(), airport.country(),
                airport.latitude(), airport.longitude());
    }

    /** Ein Flughafen des Verzeichnisses. */
    public record AirportResponse(
            String iata,
            String name,
            String city,
            String country,
            BigDecimal latitude,
            BigDecimal longitude) {
    }
}
