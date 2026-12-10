package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.PortCall;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** Ein Tag im Hafenplan einer Kreuzfahrt; ohne {@code placeName} ein Seetag. */
public record PortCallResponse(
        LocalDate date,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        LocalTime arrivalTime,
        LocalTime departureTime) {

    public static PortCallResponse of(PortCall c) {
        return new PortCallResponse(c.date(), c.placeName(), c.latitude(), c.longitude(), c.arrivalTime(),
                c.departureTime());
    }
}
