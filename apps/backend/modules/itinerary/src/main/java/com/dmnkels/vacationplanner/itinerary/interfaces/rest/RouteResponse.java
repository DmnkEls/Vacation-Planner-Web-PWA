package com.dmnkels.vacationplanner.itinerary.interfaces.rest;

import com.dmnkels.vacationplanner.itinerary.domain.Route;
import com.dmnkels.vacationplanner.itinerary.domain.RouteCost;
import com.dmnkels.vacationplanner.itinerary.domain.RoutePlace;
import com.dmnkels.vacationplanner.itinerary.domain.CarKind;
import com.dmnkels.vacationplanner.itinerary.domain.TravelMode;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Eine Strecke (#21). {@code departureDay} ist der Kalendertag der Abfahrt am Abfahrtsort,
 * {@code arrivalDay} der Kalendertag der Ankunft am Ankunftsort – jeweils in Ortszeit; daraus entsteht
 * der Tagesplan.
 *
 * @param departureDay Tag der Abfahrt am Abfahrtsort (Ortszeit der Abfahrt)
 * @param arrivalDay   Tag der Ankunft am Ankunftsort (Ortszeit der Ankunft); über die Datumsgrenze vor dem
 *                     Abfahrtstag
 * @param cost         Kosten in erfasster Währung und in Reiserwährung; leer ohne Kosten
 */
public record RouteResponse(
        UUID id,
        TravelMode mode,
        RoutePlaceResponse from,
        RoutePlaceResponse to,
        OffsetDateTime departureAt,
        OffsetDateTime arrivalAt,
        LocalDate departureDay,
        LocalDate arrivalDay,
        String number,
        String bookingReference,
        String seat,
        String luggage,
        RouteCostResponse cost,
        String link,
        String notes,
        Instant createdAt,
        CarKind carKind) {

    static RouteResponse of(Route r) {
        return new RouteResponse(r.id(), r.mode(), RoutePlaceResponse.of(r.from()), RoutePlaceResponse.of(r.to()),
                r.departureAt(), r.arrivalAt(), r.departureDay(), r.arrivalDay(), r.number(), r.bookingReference(),
                r.seat(), r.luggage(), r.cost() == null ? null : RouteCostResponse.of(r.cost()), r.link(), r.notes(),
                r.createdAt(), r.carKind());
    }

    /** Start oder Ziel; {@code resolved} = Name, Stadt und Koordinaten stammen aus dem Flughafen-Verzeichnis. */
    public record RoutePlaceResponse(
            String code,
            String name,
            String city,
            BigDecimal latitude,
            BigDecimal longitude,
            boolean resolved) {

        static RoutePlaceResponse of(RoutePlace p) {
            return new RoutePlaceResponse(p.code(), p.name(), p.city(), p.latitude(), p.longitude(), p.resolved());
        }
    }

    /**
     * @param amountInTripCurrency Kosten in Reiserwährung (Betrag × Kurs, auf Cent gerundet)
     */
    public record RouteCostResponse(
            BigDecimal amount,
            String currency,
            BigDecimal exchangeRate,
            BigDecimal amountInTripCurrency) {

        static RouteCostResponse of(RouteCost c) {
            return new RouteCostResponse(c.amount(), c.currency(), c.exchangeRate(), c.amountInTripCurrency());
        }
    }
}
