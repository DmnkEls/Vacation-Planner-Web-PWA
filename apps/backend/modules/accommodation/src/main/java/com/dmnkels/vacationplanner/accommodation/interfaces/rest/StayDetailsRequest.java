package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Unterbringung einer Unterkunft (#20) beim Anlegen und Ersetzen. Alles optional – Check-in und
 * Check-out gehören zusammen, und für „gebucht“ braucht es beide Daten (prüfung im Service).
 *
 * @param checkInTime Uhrzeit als HH:mm, z. B. 15:00; leer = Beginn des Tages
 * @param portCalls   Hafenplan einer Kreuzfahrt (je Tag Hafen oder Seetag); leer bei gewöhnlichen Unterkünften
 */
public record StayDetailsRequest(
        LocalDate checkInDate,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$",
                message = "Die Check-in-Uhrzeit im Format HH:mm angeben, z. B. 15:00.")
        String checkInTime,

        LocalDate checkOutDate,

        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$",
                message = "Die Check-out-Uhrzeit im Format HH:mm angeben, z. B. 11:00.")
        String checkOutTime,

        @Size(max = 300, message = "Die Adresse darf höchstens 300 Zeichen lang sein.")
        String address,

        @Size(max = 100, message = "Die Buchungsreferenz darf höchstens 100 Zeichen lang sein.")
        String bookingReference,

        @Size(max = 100, message = "Der Kontaktname darf höchstens 100 Zeichen lang sein.")
        String contactName,

        @Size(max = 40, message = "Die Telefonnummer darf höchstens 40 Zeichen lang sein.")
        String contactPhone,

        @Size(max = 200, message = "Die E-Mail-Adresse darf höchstens 200 Zeichen lang sein.")
        String contactEmail,

        @Valid
        @Size(max = 120, message = "Der Hafenplan darf höchstens 120 Tage haben.")
        List<PortCallRequest> portCalls) {

    public StayDetails toDomain() {
        return new StayDetails(checkInDate, parseTime(checkInTime), checkOutDate, parseTime(checkOutTime),
                address, bookingReference, contactName, contactPhone, contactEmail,
                portCalls == null ? List.of() : portCalls.stream().map(PortCallRequest::toDomain).toList());
    }

    private static LocalTime parseTime(String time) {
        return time == null || time.isBlank() ? null : LocalTime.parse(time);
    }
}
