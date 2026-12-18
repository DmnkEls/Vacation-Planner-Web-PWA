package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.application.ActivityInput;
import com.dmnkels.vacationplanner.activities.application.ActivityService;
import com.dmnkels.vacationplanner.activities.application.TourService;
import com.dmnkels.vacationplanner.activities.domain.ActivityCategory;
import com.dmnkels.vacationplanner.activities.domain.Activity;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Aktivitäten und Ausflüge je Reisetag (#23): lesen = Teilnehmer; anlegen, ändern, umsortieren,
 * löschen = OWNER/EDITOR. Jeder Aufruf nennt die tripId – eine Aktivität einer anderen Reise
 * gilt als nicht vorhanden.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/activities")
public class ActivityController {

    private final ActivityService service;
    private final TripAccess access;
    private final TripFacts trips;
    private final TourService tours;

    public ActivityController(ActivityService service, TripAccess access, TripFacts trips, TourService tours) {
        this.service = service;
        this.access = access;
        this.trips = trips;
        this.tours = tours;
    }

    /** Alle Aktivitäten der Reise; mit {@code on} nur die eines Tages. */
    @GetMapping
    public List<ActivityResponse> listActivities(@PathVariable UUID tripId,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on,
                           Principal principal) {
        access.requireView(tripId, CurrentUser.id(principal));
        Map<UUID, TourService.Tour> byActivity = tours.findByTrip(tripId);
        return service.list(tripId).stream()
                .filter(a -> on == null || a.date().equals(on))
                .map(a -> respond(a, tripId, byActivity)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ActivityResponse addActivity(@PathVariable UUID tripId,
                          @RequestBody @Valid ActivityRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        Activity a = service.add(tripId, toInput(req));
        tours.save(a.id(), tourOf(a, req));
        return respond(a, tripId, tours.find(a.id()).orElse(null));
    }

    /** Ersetzt alle Details; Anlegezeitpunkt bleibt. */
    @PutMapping("/{activityId}")
    public ActivityResponse updateActivity(@PathVariable UUID tripId, @PathVariable UUID activityId,
                             @RequestBody @Valid ActivityRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        Activity a = service.update(tripId, activityId, toInput(req));
        tours.save(a.id(), tourOf(a, req));
        return respond(a, tripId, tours.find(a.id()).orElse(null));
    }

    /** Setzt die Reihenfolge eines Tages ({@code ids} = alle Aktivitäten dieses Tages) und liefert sie zurück. */
    @PutMapping("/order")
    public List<ActivityResponse> orderActivities(@PathVariable UUID tripId,
                            @RequestBody @Valid ActivityOrderRequest req, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        Map<UUID, TourService.Tour> byActivity = tours.findByTrip(tripId);
        return service.reorder(tripId, req.date(), req.ids()).stream().map(a -> respond(a, tripId, byActivity)).toList();
    }

    @DeleteMapping("/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeActivity(@PathVariable UUID tripId, @PathVariable UUID activityId, Principal principal) {
        access.requireEdit(tripId, CurrentUser.id(principal));
        service.remove(tripId, activityId);
    }

    private ActivityResponse respond(Activity activity, UUID tripId, Map<UUID, TourService.Tour> byActivity) {
        return respond(activity, tripId, byActivity.get(activity.id()));
    }

    private ActivityResponse respond(Activity activity, UUID tripId, TourService.Tour tour) {
        return ActivityResponse.of(activity, trips.factOfOrDefault(tripId).currency(),
                tour == null ? null : TourBody.of(tour));
    }

    /** Eine Tour gehört nur zur Kategorie TOUR; bei jeder anderen Kategorie wird sie entfernt. */
    private static TourService.Tour tourOf(Activity a, ActivityRequest req) {
        if (a.category() != ActivityCategory.TOUR || req.tour() == null) {
            return null;
        }
        return req.tour().toTour();
    }

    private static ActivityInput toInput(ActivityRequest req) {
        return new ActivityInput(req.date(), req.startTime(), req.title(), req.category(), req.placeName(),
                req.latitude(), req.longitude(), req.amount(), req.currency(), req.exchangeRate(),
                req.bookingStatus(), req.link(), req.notes());
    }
}
