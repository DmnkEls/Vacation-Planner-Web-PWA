package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.names.PlaceNameTranslator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * `GET /api/v1/place-names/translation?name=上島珈琲店` liefert eine deutsche Übersetzung oder Umschrift, falls das
 * Sprachmodell eine hat. Ohne Treffer kommt ein leeres Objekt, nie ein Fehler – die App zeigt dann den Originalnamen.
 */
@RestController
@RequestMapping("/api/v1/place-names")
public class PlaceNameController {

    private final PlaceNameTranslator translator;

    public PlaceNameController(PlaceNameTranslator translator) {
        this.translator = translator;
    }

    @GetMapping("/translation")
    public Map<String, String> translation(@RequestParam("name") String name) {
        return translator.translate(name)
                .map(translated -> Map.of("translation", translated))
                .orElseGet(Map::of);
    }
}
