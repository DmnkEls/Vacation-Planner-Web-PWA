package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.application.PackingService;
import com.dmnkels.vacationplanner.packing.domain.PackingItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/packing")
public class PackingController {

    private final PackingService service;

    public PackingController(PackingService service) {
        this.service = service;
    }

    @GetMapping
    public List<PackingItem> list(@PathVariable UUID tripId) {
        return service.list(tripId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PackingItem add(@PathVariable UUID tripId, @RequestBody @Valid AddItemRequest req) {
        return service.add(tripId, req.text());
    }

    @PostMapping("/{itemId}/toggle")
    public void toggle(@PathVariable UUID tripId, @PathVariable UUID itemId) {
        service.toggle(itemId);
    }

    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tripId, @PathVariable UUID itemId) {
        service.remove(itemId);
    }

    public record AddItemRequest(@NotBlank String text) {
    }
}
