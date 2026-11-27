package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.common.domain.TripCurrencies;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccommodationServiceTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID OTHER_TRIP = UUID.randomUUID();

    @Mock
    AccommodationOptionRepository options;

    @Mock
    TripCurrencies trips;

    @InjectMocks
    AccommodationService service;

    @Test
    void addStoresANewOptionAsWatchingInTheTripCurrency() {
        when(trips.currencyOfOrDefault(TRIP)).thenReturn("EUR");
        when(options.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccommodationOption saved = service.add(TRIP,
                input("Fjordhus", new BigDecimal("120"), PriceUnit.PER_NIGHT, 3, null, null));

        assertThat(saved.tripId()).isEqualTo(TRIP);
        assertThat(saved.status()).isEqualTo(OptionStatus.WATCHING);
        assertThat(saved.board()).isEqualTo(Board.NONE);
        assertThat(saved.price().currency()).isEqualTo("EUR");
        assertThat(saved.price().exchangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(saved.price().total()).isEqualByComparingTo("360");
        verify(options).save(any());
    }

    @Test
    void foreignCurrencyIsStoredWithItsRate() {
        when(trips.currencyOfOrDefault(TRIP)).thenReturn("EUR");
        when(options.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccommodationOption saved = service.add(TRIP,
                input("Hytte", new BigDecimal("4500"), PriceUnit.TOTAL, 3, "NOK", new BigDecimal("0.085")));

        assertThat(saved.price().currency()).isEqualTo("NOK");
        assertThat(saved.price().exchangeRate()).isEqualByComparingTo("0.085");
        assertThat(saved.price().totalInTripCurrency()).isEqualByComparingTo("382.50");
    }

    @Test
    void addRejectsAForeignCurrencyWithoutRate() {
        when(trips.currencyOfOrDefault(TRIP)).thenReturn("EUR");

        assertThatThrownBy(() -> service.add(TRIP,
                input("Hytte", new BigDecimal("4500"), PriceUnit.TOTAL, 3, "NOK", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Kurs");
        verify(options, never()).save(any());
    }

    @Test
    void addStopsAtTheOptionsLimit() {
        when(options.countByTripId(TRIP)).thenReturn((long) AccommodationService.MAX_OPTIONS_PER_TRIP);

        assertThatThrownBy(() -> service.add(TRIP,
                input("Zu viel", new BigDecimal("100"), PriceUnit.TOTAL, null, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(String.valueOf(AccommodationService.MAX_OPTIONS_PER_TRIP));
        verify(options, never()).save(any());
    }

    @Test
    void updateReplacesDetailsButKeepsStatusAndCreatedAt() {
        AccommodationOption current = stored(TRIP, OptionStatus.BOOKED);
        when(options.findById(current.id())).thenReturn(Optional.of(current));
        when(trips.currencyOfOrDefault(TRIP)).thenReturn("EUR");
        when(options.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccommodationOption updated = service.update(TRIP, current.id(),
                input("Fjordhus Cabin", new BigDecimal("130"), PriceUnit.PER_NIGHT, 4, null, null));

        assertThat(updated.id()).isEqualTo(current.id());
        assertThat(updated.name()).isEqualTo("Fjordhus Cabin");
        assertThat(updated.price().total()).isEqualByComparingTo("520");
        assertThat(updated.status()).isEqualTo(OptionStatus.BOOKED);
        assertThat(updated.createdAt()).isEqualTo(Instant.EPOCH);
    }

    @Test
    void optionsOfAnotherTripDoNotExist() {
        AccommodationOption foreign = stored(OTHER_TRIP, OptionStatus.WATCHING);
        when(options.findById(foreign.id())).thenReturn(Optional.of(foreign));
        AccommodationOptionInput in = input("Neu", null, null, null, null, null);

        assertThatThrownBy(() -> service.update(TRIP, foreign.id(), in))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        assertThatThrownBy(() -> service.changeStatus(TRIP, foreign.id(), OptionStatus.BOOKED))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        assertThatThrownBy(() -> service.remove(TRIP, foreign.id()))
                .isInstanceOf(AccommodationOptionNotFoundException.class);
        verify(options, never()).save(any());
        verify(options, never()).deleteById(any());
    }

    @Test
    void changeStatusAllowsEveryTransition() {
        AccommodationOption current = stored(TRIP, OptionStatus.WATCHING);
        when(options.findById(current.id())).thenReturn(Optional.of(current));
        when(options.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.changeStatus(TRIP, current.id(), OptionStatus.BOOKED).status())
                .isEqualTo(OptionStatus.BOOKED);
        assertThat(service.changeStatus(TRIP, current.id(), OptionStatus.DISCARDED).status())
                .isEqualTo(OptionStatus.DISCARDED);
    }

    @Test
    void bookedOptionsCannotBeDeleted() {
        AccommodationOption booked = stored(TRIP, OptionStatus.BOOKED);
        when(options.findById(booked.id())).thenReturn(Optional.of(booked));

        assertThatThrownBy(() -> service.remove(TRIP, booked.id()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("gebucht");
        verify(options, never()).deleteById(any());
    }

    @Test
    void otherOptionsCanBeDeleted() {
        AccommodationOption discarded = stored(TRIP, OptionStatus.DISCARDED);
        when(options.findById(discarded.id())).thenReturn(Optional.of(discarded));

        service.remove(TRIP, discarded.id());

        verify(options).deleteById(discarded.id());
    }

    @Test
    void bookedOptionsCountAsAccommodationsOfTheTrip() {
        when(options.countBookedByTripId(TRIP)).thenReturn(2L);

        assertThat(service.countAccommodations(TRIP)).isEqualTo(2);
        assertThat(service.countRoutes(TRIP)).isZero();
    }

    @Test
    void deleteByTripRemovesEverything() {
        service.deleteByTrip(TRIP);
        verify(options).deleteByTripId(TRIP);
    }

    private static AccommodationOptionInput input(String name, BigDecimal amount, PriceUnit unit, Integer nights,
                                                  String currency, BigDecimal rate) {
        return new AccommodationOptionInput(name, "Bergen", null, null, null, amount, unit, nights, currency, rate,
                null, null, null, null);
    }

    private static AccommodationOption stored(UUID tripId, OptionStatus status) {
        OptionPrice price = OptionPrice.of(new BigDecimal("120"), PriceUnit.PER_NIGHT, 3, "EUR", null)
                .inTripCurrency("EUR");
        return new AccommodationOption(UUID.randomUUID(), tripId, "Fjordhus", null, null, null, null, price,
                null, null, Board.NONE, null, status, Instant.EPOCH);
    }
}
