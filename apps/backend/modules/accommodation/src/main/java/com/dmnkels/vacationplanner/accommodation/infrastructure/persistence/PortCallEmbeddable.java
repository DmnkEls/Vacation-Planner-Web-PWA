package com.dmnkels.vacationplanner.accommodation.infrastructure.persistence;

import com.dmnkels.vacationplanner.accommodation.domain.PortCall;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** Ein Tag im Hafenplan (Tabelle {@code accommodation.port_calls}). */
@Embeddable
public class PortCallEmbeddable {

    @Column(name = "call_date", nullable = false)
    private LocalDate callDate;
    @Column(name = "place_name")
    private String placeName;
    @Column(name = "latitude")
    private BigDecimal latitude;
    @Column(name = "longitude")
    private BigDecimal longitude;
    @Column(name = "arrival_time")
    private LocalTime arrivalTime;
    @Column(name = "departure_time")
    private LocalTime departureTime;

    public PortCallEmbeddable() {
    }

    static PortCallEmbeddable of(PortCall c) {
        PortCallEmbeddable e = new PortCallEmbeddable();
        e.callDate = c.date();
        e.placeName = c.placeName();
        e.latitude = c.latitude();
        e.longitude = c.longitude();
        e.arrivalTime = c.arrivalTime();
        e.departureTime = c.departureTime();
        return e;
    }

    PortCall toDomain() {
        return new PortCall(callDate, placeName, latitude, longitude, arrivalTime, departureTime);
    }
}
