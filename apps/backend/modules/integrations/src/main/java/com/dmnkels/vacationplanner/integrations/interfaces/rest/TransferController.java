package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.transfers.TransferOption;
import com.dmnkels.vacationplanner.integrations.transfers.TransferService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Transferoptionen Ankunftsort → Unterkunft (#212). Keine externe Abfrage: Schätzung aus den Koordinaten. */
@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private final TransferService service;

    public TransferController(TransferService service) {
        this.service = service;
    }

    @GetMapping
    public List<TransferOption> options(@RequestParam double fromLat, @RequestParam double fromLon,
                                        @RequestParam double toLat, @RequestParam double toLon) {
        return service.options(fromLat, fromLon, toLat, toLon);
    }
}
