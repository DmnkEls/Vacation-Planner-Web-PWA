package com.dmnkels.vacationplanner.packing.interfaces.rest;

import com.dmnkels.vacationplanner.packing.application.PackingService;
import com.dmnkels.vacationplanner.packing.application.PackingShareService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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

/**
 * Packliste über einen geteilten Link (#211). Der Link ersetzt die Teilnehmer-Rolle: wer ihn hat und angemeldet
 * ist, darf die Packliste lesen und bearbeiten. Die Reise selbst bleibt unsichtbar.
 */
@RestController
@RequestMapping("/api/v1/packing/shared/{token}")
public class PackingSharedController {

    private final PackingService packing;
    private final PackingShareService shares;

    public PackingSharedController(PackingService packing, PackingShareService shares) {
        this.packing = packing;
        this.shares = shares;
    }

    @GetMapping
    public List<PackingItemResponse> list(@PathVariable String token) {
        return packing.list(shares.resolveTrip(token)).stream().map(PackingItemResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PackingItemResponse add(@PathVariable String token, @RequestBody @Valid AddItemRequest req) {
        return PackingItemResponse.of(packing.add(shares.resolveTrip(token), req.text()));
    }

    @PostMapping("/{itemId}/toggle")
    public PackingItemResponse toggle(@PathVariable String token, @PathVariable UUID itemId) {
        return PackingItemResponse.of(packing.toggle(shares.resolveTrip(token), itemId));
    }

    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String token, @PathVariable UUID itemId) {
        packing.remove(shares.resolveTrip(token), itemId);
    }

    public record AddItemRequest(@NotBlank @Size(max = 255) String text) {
    }
}
