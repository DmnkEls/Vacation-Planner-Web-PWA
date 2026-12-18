package com.dmnkels.vacationplanner.activities.interfaces.rest;

import com.dmnkels.vacationplanner.activities.application.TourService;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * Tour in Anfrage und Antwort: Endpunkt und Stops in Reihenfolge. Der Startpunkt ist der Ort der Aktivität.
 * Die Prüfung der Werte macht {@link TourService.Tour}; ein Verstoß kommt als 422 zurück.
 */
public record TourBody(String endPlaceName, BigDecimal endLatitude, BigDecimal endLongitude, List<StopBody> stops) {

    public record StopBody(String name, BigDecimal latitude, BigDecimal longitude, LocalTime time, String note) {
    }

    public static TourBody of(TourService.Tour tour) {
        return new TourBody(tour.endPlaceName(), tour.endLatitude(), tour.endLongitude(),
                tour.stops().stream()
                        .map(s -> new StopBody(s.name(), s.latitude(), s.longitude(), s.time(), s.note()))
                        .toList());
    }

    public TourService.Tour toTour() {
        List<TourService.Stop> list = stops == null ? List.of() : stops.stream()
                .map(s -> new TourService.Stop(s.name(), s.latitude(), s.longitude(), s.time(), s.note()))
                .toList();
        return new TourService.Tour(endPlaceName, endLatitude, endLongitude, list);
    }
}
