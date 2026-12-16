package com.dmnkels.vacationplanner.itinerary.application;

import com.dmnkels.vacationplanner.common.domain.BookingImports;
import com.dmnkels.vacationplanner.itinerary.domain.CarKind;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Strecken aus „Buchung importieren“ (#114) – über den Port, den {@code integrations} kennt. */
@Component
public class RouteBookingImport implements BookingImports.Routes {

    private final ItineraryService service;

    public RouteBookingImport(ItineraryService service) {
        this.service = service;
    }

    @Override
    public Optional<BookingImports.AirportFact> airport(String iata) {
        return service.findAirport(iata).map(a -> new BookingImports.AirportFact(a.iata(), a.name(), a.city(),
                a.country(), a.latitude(), a.longitude()));
    }

    @Override
    public UUID add(UUID tripId, BookingImports.ImportedRoute r) {
        TravelMode mode = TravelMode.valueOf(r.mode());
        return service.add(tripId, new RouteInput(mode, place(r.fromCode(), r.fromName()), place(r.toCode(), r.toName()),
                r.departureAt(), r.arrivalAt(), r.number(), r.bookingReference(), null, null, r.amount(), r.currency(),
                r.exchangeRate(), null, r.notes())).id();
    }

    /** Mietwagen mit Koordinaten für Abholung und Rückgabe, damit die Stationen auf der Karte erscheinen. */
    @Override
    public UUID addWithCoordinates(UUID tripId, BookingImports.ImportedRoute r) {
        TravelMode mode = TravelMode.valueOf(r.mode());
        return service.add(tripId, new RouteInput(mode,
                placeAt(r.fromCode(), r.fromName(), r.fromLatitude(), r.fromLongitude()),
                placeAt(r.toCode(), r.toName(), r.toLatitude(), r.toLongitude()),
                r.departureAt(), r.arrivalAt(), r.number(), r.bookingReference(), null, null, r.amount(), r.currency(),
                r.exchangeRate(), null, r.notes(), CarKind.RENTAL)).id();
    }

    @Override
    public boolean has(UUID tripId, String number, LocalDate departureDay) {
        String wanted = norm(number);
        return !wanted.isEmpty() && service.list(tripId).stream()
                .anyMatch(r -> norm(r.number()).equals(wanted) && r.departureDay().equals(departureDay));
    }

    @Override
    public boolean hasBookingReference(UUID tripId, String bookingReference) {
        String wanted = norm(bookingReference);
        return !wanted.isEmpty() && service.list(tripId).stream().anyMatch(r -> norm(r.bookingReference()).equals(wanted));
    }

    private static String norm(String number) {
        return number == null ? "" : number.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static RoutePlace place(String code, String name) {
        return new RoutePlace(code, name, null, null, null, false);
    }

    private static RoutePlace placeAt(String code, String name, java.math.BigDecimal lat, java.math.BigDecimal lon) {
        return new RoutePlace(code, name, null, lat, lon, false);
    }
}
