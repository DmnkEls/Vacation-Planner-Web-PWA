package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccommodationDeadlinesTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final LocalDate CHECK_IN = LocalDate.of(2027, 6, 14);

    private final AccommodationOptionRepository options = mock(AccommodationOptionRepository.class);
    private final AccommodationDeadlines deadlines = new AccommodationDeadlines(options);

    @Test
    void gemeldetWerdenStornoUndCheckInDerGebuchtenUnterkunft() {
        AccommodationOption gebucht = option("Hotel Colombo", OptionStatus.BOOKED,
                OptionPrice.of(new BigDecimal("1200"), PriceUnit.TOTAL, null, "EUR", null),
                LocalDate.of(2027, 5, 1),
                new StayDetails(CHECK_IN, null, CHECK_IN.plusDays(4), null, null, null, null, null, null));
        when(options.findByTripId(TRIP)).thenReturn(List.of(gebucht));

        List<TripDeadlines.TripDeadline> result = deadlines.deadlinesOf(TRIP);

        assertThat(result).extracting(TripDeadlines.TripDeadline::dueOn, TripDeadlines.TripDeadline::kind,
                        TripDeadlines.TripDeadline::title, TripDeadlines.TripDeadline::doneOn)
                .containsExactly(
                        tuple(LocalDate.of(2027, 5, 1), AccommodationDeadlines.CANCELLATION, "Hotel Colombo", null),
                        tuple(CHECK_IN, AccommodationDeadlines.CHECKIN, "Hotel Colombo", null));
        assertThat(result).extracting(TripDeadlines.TripDeadline::amountInTripCurrency)
                .containsExactly(new BigDecimal("1200.00"), null);
        assertThat(result).allMatch(d -> gebucht.id().equals(d.referenceId()));
        // An- und Restzahlung gehören ins Budget (Review zu PR #56): hier gibt es dafür keine Fristen
        assertThat(result).noneMatch(d -> d.kind().contains("DEPOSIT") || d.kind().contains("BALANCE"));
    }

    @Test
    void stornoEinerFremdwaehrigenUnterkunftWirdInReiserwaehrungGemeldet() {
        AccommodationOption gebucht = option("B&B", OptionStatus.BOOKED,
                OptionPrice.of(new BigDecimal("540"), PriceUnit.TOTAL, null, "USD", new BigDecimal("0.9")),
                LocalDate.of(2027, 5, 20),
                new StayDetails(CHECK_IN, null, CHECK_IN.plusDays(3), null, null, null, null, null, null));
        when(options.findByTripId(TRIP)).thenReturn(List.of(gebucht));

        List<TripDeadlines.TripDeadline> result = deadlines.deadlinesOf(TRIP);

        assertThat(result).extracting(TripDeadlines.TripDeadline::kind)
                .containsExactly(AccommodationDeadlines.CANCELLATION, AccommodationDeadlines.CHECKIN);
        assertThat(result.get(0).amountInTripCurrency()).isEqualByComparingTo("486.00"); // 540 USD × 0,9
    }

    @Test
    void nichtGebuchteOptionenUndFehlendeAngabenTauchenNichtAuf() {
        AccommodationOption beobachtet = option("Ferienwohnung", OptionStatus.WATCHING,
                OptionPrice.of(new BigDecimal("800"), PriceUnit.TOTAL, null, "EUR", null),
                LocalDate.of(2027, 4, 15), null);
        AccommodationOption gebuchtOhneDetails = option("Hostel", OptionStatus.BOOKED, null, null, null);
        when(options.findByTripId(TRIP)).thenReturn(List.of(beobachtet, gebuchtOhneDetails));

        assertThat(deadlines.deadlinesOf(TRIP)).isEmpty();
    }

    private static AccommodationOption option(String name, OptionStatus status, OptionPrice price,
                                              LocalDate freeCancellationUntil, StayDetails stay) {
        return new AccommodationOption(UUID.randomUUID(), TRIP, name, "Lissabon", null, null, null, price,
                freeCancellationUntil, null, null, null, stay, 1, status, null);
    }
}
