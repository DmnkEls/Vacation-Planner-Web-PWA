package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Unterbringung einer Unterkunft (#20); ohne Angaben sind alle Felder leer. {@code portCalls}: Hafenplan einer Kreuzfahrt. */
public record StayDetailsResponse(
        LocalDate checkInDate,
        LocalTime checkInTime,
        LocalDate checkOutDate,
        LocalTime checkOutTime,
        String address,
        String bookingReference,
        String contactName,
        String contactPhone,
        String contactEmail,
        List<PortCallResponse> portCalls) {

    public static StayDetailsResponse of(StayDetails s) {
        return new StayDetailsResponse(s.checkInDate(), s.checkInTime(), s.checkOutDate(), s.checkOutTime(),
                s.address(), s.bookingReference(), s.contactName(), s.contactPhone(), s.contactEmail(),
                s.portCalls().stream().map(PortCallResponse::of).toList());
    }
}
