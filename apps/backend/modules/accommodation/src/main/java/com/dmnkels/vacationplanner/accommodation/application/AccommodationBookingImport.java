package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.BookingImports;
import org.springframework.stereotype.Component;

import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Unterkünfte aus „Buchung importieren“ (#114) – über den Port, den {@code integrations} kennt. */
@Component
public class AccommodationBookingImport implements BookingImports.Stays {

    private final AccommodationService service;

    public AccommodationBookingImport(AccommodationService service) {
        this.service = service;
    }

    @Override
    public BookingImports.AddedStay add(UUID tripId, BookingImports.ImportedStay s) {
        StayDetails stay = new StayDetails(s.checkInDate(), s.checkInTime(), s.checkOutDate(), s.checkOutTime(),
                s.address(), s.bookingReference(), null, s.contactPhone(), s.contactEmail());
        Integer nights = s.checkInDate() == null ? null
                : (int) ChronoUnit.DAYS.between(s.checkInDate(), s.checkOutDate());
        AccommodationOption option = service.add(tripId, new AccommodationOptionInput(s.name(), s.placeName(), s.latitude(),
                s.longitude(), null, s.amount(), s.amount() == null ? null : PriceUnit.TOTAL,
                s.amount() == null ? null : nights, s.currency(), s.exchangeRate(), null, null, board(s.board()), s.notes(),
                stay));
        // Erst fragen, dann buchen: Eine abgefangene Ausnahme hätte die Transaktion schon als „nur Rollback“ markiert,
        // und die Unterkunft wäre gar nicht gespeichert worden.
        Optional<String> problem = service.whyNotBookable(tripId, option.id());
        if (problem.isEmpty()) {
            service.changeStatus(tripId, option.id(), OptionStatus.BOOKED);
        }
        return new BookingImports.AddedStay(option.id(), problem.orElse(null));
    }

    private static Board board(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Board.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public boolean hasBookingReference(UUID tripId, String bookingReference) {
        String wanted = bookingReference.trim().toUpperCase(Locale.ROOT);
        return service.list(tripId).stream()
                .map(o -> o.stay() == null ? null : o.stay().bookingReference())
                .anyMatch(r -> r != null && r.trim().toUpperCase(Locale.ROOT).equals(wanted));
    }
}
