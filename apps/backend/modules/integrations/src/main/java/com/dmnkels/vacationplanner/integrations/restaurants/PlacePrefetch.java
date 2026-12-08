package com.dmnkels.vacationplanner.integrations.restaurants;

import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.domain.TripPlaces;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holt Restaurants und Orte für Unternehmungen vorab (Zwischenspeicher): für das Reiseziel und für jede Unterkunft,
 * die jemand in die Planung aufgenommen hat. Wer die Liste später öffnet, filtert nur noch, statt auf OpenStreetMap
 * zu warten. Der Lauf ist bewusst zurückhaltend, denn Overpass ist ein freier Dienst: höchstens
 * {@code app.prefetch.max-per-run} Abfragen je Lauf, eine nach der anderen. Ein veralteter Eintrag wird nur für
 * Reisen erneuert, die bald beginnen oder laufen; für alles andere genügt das einmalige Holen.
 */
@Component
public class PlacePrefetch {

    private static final Logger log = LoggerFactory.getLogger(PlacePrefetch.class);

    private final RestaurantService restaurants;
    private final TripFacts trips;
    private final ObjectProvider<TripPlaces> places;
    private final Clock clock;
    private final boolean enabled;
    private final int maxPerRun;
    private final int refreshWithinDays;
    private final AtomicBoolean running = new AtomicBoolean();

    public PlacePrefetch(RestaurantService restaurants, TripFacts trips, ObjectProvider<TripPlaces> places, Clock clock,
                         @Value("${app.prefetch.enabled:true}") boolean enabled,
                         @Value("${app.prefetch.max-per-run:6}") int maxPerRun,
                         @Value("${app.prefetch.refresh-within-days:30}") int refreshWithinDays) {
        this.restaurants = restaurants;
        this.trips = trips;
        this.places = places;
        this.clock = clock;
        this.enabled = enabled;
        this.maxPerRun = Math.max(1, maxPerRun);
        this.refreshWithinDays = refreshWithinDays;
    }

    @Scheduled(fixedDelayString = "${app.prefetch.interval:PT20M}", initialDelayString = "${app.prefetch.initial-delay:PT2M}")
    public void run() {
        if (!enabled || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            int started = prefetch();
            if (started > 0) {
                log.info("[prefetch] {} Abfragen für Orte in der Nähe gestartet", started);
            }
        } catch (RuntimeException e) {
            log.warn("[prefetch] Lauf abgebrochen: {}", e.getMessage());
        } finally {
            running.set(false);
        }
    }

    /** Ein Durchgang über alle Reisen; liefert die Zahl gestarteter Abfragen. */
    int prefetch() {
        LocalDate today = LocalDate.now(clock);
        int started = 0;
        for (UUID tripId : trips.allTripIds()) {
            TripFact fact = trips.factOf(tripId).orElse(null);
            if (fact == null || (fact.endDate() != null && fact.endDate().isBefore(today))) {
                continue; // vorbei
            }
            boolean soon = fact.startDate() != null && !fact.startDate().isAfter(today.plusDays(refreshWithinDays));
            for (TripPlaces.Spot spot : spotsOf(tripId)) {
                if (started >= maxPerRun) {
                    return started;
                }
                try {
                    started += restaurants.warm(spot.latitude(), spot.longitude(), soon);
                } catch (IllegalArgumentException e) {
                    // ungültige Koordinaten einer Option: überspringen
                }
            }
        }
        return started;
    }

    private List<TripPlaces.Spot> spotsOf(UUID tripId) {
        Set<TripPlaces.Spot> spots = new LinkedHashSet<>();
        trips.destinationOf(tripId).ifPresent(d -> spots.add(new TripPlaces.Spot(d.latitude(), d.longitude())));
        places.orderedStream().forEach(p -> spots.addAll(p.spotsOf(tripId)));
        return new ArrayList<>(spots);
    }
}
