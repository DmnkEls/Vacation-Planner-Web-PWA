package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.integrations.menus.MenuService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Speisekarten (#116): `GET /api/v1/menus?id=node/1&id=node/2` liefert, was bekannt ist; `POST /api/v1/menus`
 * merkt ein Restaurant für die nächste Nacht vor; `POST /api/v1/menus/nearest` die nächsten einer Liste.
 */
@RestController
@RequestMapping("/api/v1/menus")
public class MenuController {

    private final MenuService service;

    public MenuController(MenuService service) {
        this.service = service;
    }

    @GetMapping
    public List<MenuService.MenuInfo> menus(@RequestParam(name = "id", required = false) List<String> ids) {
        return ids == null ? List.of() : service.find(ids);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void request(@RequestBody MenuService.Request request) {
        service.request(request);
    }

    @PostMapping("/nearest")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void nearest(@RequestBody List<MenuService.Request> requests) {
        service.enqueueNearest(requests);
    }
}
