package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.BookingImports;
import org.springframework.stereotype.Component;

import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

/** Unterkünfte aus „Buchung importieren“ (#114) – über den Port, den {@code integrations} kennt. */
@Component
public class AccommodationBookingImport implements BookingImports.Stays {

    private final AccommodationService service;

    public AccommodationBookingImport(AccommodationService service) {
        this.service = service;
    }

    @Override
    public UUID add(UUID tripId, BookingImports.ImportedStay s) {
        StayDetails stay = new StayDetails(s.checkInDate(), s.checkInTime(), s.checkOutDate(), s.checkOutTime(),
                s.address(), s.bookingReference(), null, s.contactPhone(), s.contactEmail());
        Integer nights = s.checkInDate() == null ? null
                : (int) ChronoUnit.DAYS.between(s.checkInDate(), s.checkOutDate());
        AccommodationOption option = service.add(tripId, new AccommodationOptionInput(s.name(), null, s.latitude(),
                s.longitude(), null, s.amount(), s.amount() == null ? null : PriceUnit.TOTAL,
                s.amount() == null ? null : nights, s.currency(), s.exchangeRate(), null, null, null, s.notes(), stay));
        try {
            service.changeStatus(tripId, option.id(), OptionStatus.BOOKED);
        } catch (RuntimeException e) {
            // Zeitraum passt nicht zur Reise – bleibt „im Blick“, die Prüfung zeigt es
        }
        return option.id();
    }

    @Override
    public boolean hasBookingReference(UUID tripId, String bookingReference) {
        String wanted = bookingReference.trim().toUpperCase(Locale.ROOT);
        return service.list(tripId).stream()
                .map(o -> o.stay() == null ? null : o.stay().bookingReference())
                .anyMatch(r -> r != null && r.trim().toUpperCase(Locale.ROOT).equals(wanted));
    }
}
