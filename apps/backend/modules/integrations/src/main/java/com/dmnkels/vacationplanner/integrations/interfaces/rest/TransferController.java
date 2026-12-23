package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.transfers.DirectRideService;
import com.dmnkels.vacationplanner.integrations.transfers.DirectRides;
import com.dmnkels.vacationplanner.integrations.transfers.TransferOption;
import com.dmnkels.vacationplanner.integrations.transfers.TransferService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/** Transfer Ankunftsort ↔ Unterkunft: Schätzung aus den Koordinaten (#212), Direktfahrten aus dem Fahrplan (#17). */
@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private final TransferService service;
    private final DirectRideService directRides;

    public TransferController(TransferService service, DirectRideService directRides) {
        this.service = service;
        this.directRides = directRides;
    }

    @GetMapping
    public List<TransferOption> options(@RequestParam double fromLat, @RequestParam double fromLon,
                                        @RequestParam double toLat, @RequestParam double toLon) {
        return service.options(fromLat, fromLon, toLat, toLon);
    }

    /** Fahrten ohne Umstieg; {@code at} ist Ortszeit: frühester Einstieg oder mit {@code arriveBy} späteste Ankunft. */
    @GetMapping("/direct")
    public DirectRides direct(@RequestParam double fromLat, @RequestParam double fromLon,
                              @RequestParam double toLat, @RequestParam double toLon,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at,
                              @RequestParam(defaultValue = "false") boolean arriveBy,
                              @RequestParam(defaultValue = "false") boolean airport) {
        return directRides.find(fromLat, fromLon, toLat, toLon, at, arriveBy, airport);
    }
}
