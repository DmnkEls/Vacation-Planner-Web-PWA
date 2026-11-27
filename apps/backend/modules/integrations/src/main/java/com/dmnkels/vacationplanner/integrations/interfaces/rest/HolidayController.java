package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.holiday.HolidayResponse;
import com.dmnkels.vacationplanner.integrations.holiday.HolidayService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Gesetzliche Feiertage für den Kalender (#17): `GET /api/v1/holidays?from=2027-05-01&to=2027-05-31&subdivision=nw`.
 * Ungültige Zeiträume oder Bundesländer antworten mit 422 (ProblemDetail).
 */
@RestController
@RequestMapping("/api/v1/holidays")
public class HolidayController {

    private final HolidayService service;

    public HolidayController(HolidayService service) {
        this.service = service;
    }

    @GetMapping
    public List<HolidayResponse> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String subdivision) {
        return service.holidays(from, to, subdivision).stream()
                .map(h -> new HolidayResponse(h.getDate(), HolidayService.name(h)))
                .toList();
    }
}
