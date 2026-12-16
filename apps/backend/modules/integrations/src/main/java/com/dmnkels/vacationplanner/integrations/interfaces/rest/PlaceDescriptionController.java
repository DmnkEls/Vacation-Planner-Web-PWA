package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.wiki.PlaceDescriptionService;
import com.dmnkels.vacationplanner.integrations.wiki.PlaceDescriptionService.Description;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Kurzbeschreibung für Orte ohne Wikipedia-Eintrag (#213): Wikipedia, Wikivoyage oder ein Satz aus den Tags. */
@RestController
@RequestMapping("/api/v1/place-descriptions")
public class PlaceDescriptionController {

    private final PlaceDescriptionService service;

    public PlaceDescriptionController(PlaceDescriptionService service) {
        this.service = service;
    }

    @GetMapping
    public Description describe(@RequestParam String name,
                                @RequestParam(required = false) String wikidata,
                                @RequestParam(required = false) String category,
                                @RequestParam(required = false) String city) {
        if (name == null || name.isBlank() || name.length() > 200) {
            throw new IllegalArgumentException("Name angeben (höchstens 200 Zeichen).");
        }
        return service.describe(name.trim(), wikidata, category, city);
    }
}
