package com.dmnkels.vacationplanner.collaboration.interfaces.rest;

import com.dmnkels.vacationplanner.collaboration.application.ParticipantNotFoundException;
import com.dmnkels.vacationplanner.collaboration.application.ParticipantService;
import com.dmnkels.vacationplanner.collaboration.domain.Participant;
import com.dmnkels.vacationplanner.collaboration.domain.ParticipantRole;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/participants")
public class ParticipantController {

    private final ParticipantService service;

    public ParticipantController(ParticipantService service) {
        this.service = service;
    }

    @GetMapping
    public List<ParticipantResponse> list(@PathVariable UUID tripId) {
        return service.list(tripId).stream()
                .map(p -> new ParticipantResponse(p.tripId(), p.userId(), p.role()))
                .toList();
    }

    @PostMapping
    public ResponseEntity<ParticipantResponse> invite(@PathVariable UUID tripId,
                                                     @RequestBody @Valid InviteRequest req) {
        Participant saved = service.invite(tripId, req.userId(), req.role());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ParticipantResponse(saved.tripId(), saved.userId(), saved.role()));
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tripId, @PathVariable UUID userId) {
        service.remove(tripId, userId);
    }

    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(ParticipantNotFoundException.class)
        public ResponseEntity<Map<String, Object>> notFound(ParticipantNotFoundException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "participant_not_found", "message", ex.getMessage()));
        }
    }
}
