package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;

import java.time.LocalDate;
import java.time.LocalTime;

/** Unterbringung einer Unterkunft (#20); ohne Angaben sind alle Felder leer. */
public record StayDetailsResponse(
        LocalDate checkInDate,
        LocalTime checkInTime,
        LocalDate checkOutDate,
        LocalTime checkOutTime,
        String address,
        String bookingReference,
        String contactName,
        String contactPhone,
        String contactEmail) {

    public static StayDetailsResponse of(StayDetails s) {
        return new StayDetailsResponse(s.checkInDate(), s.checkInTime(), s.checkOutDate(), s.checkOutTime(),
                s.address(), s.bookingReference(), s.contactName(), s.contactPhone(), s.contactEmail());
    }
}
