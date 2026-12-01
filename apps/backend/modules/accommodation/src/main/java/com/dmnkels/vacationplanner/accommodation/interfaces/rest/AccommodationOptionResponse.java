package com.dmnkels.vacationplanner.accommodation.interfaces.rest;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Eine Unterkunfts-Option. Preise stehen einmal in der erfassten Währung ({@code pricePerNight},
 * {@code priceTotal}) und einmal, mit dem erfassten Kurs umgerechnet, in der Reiserwährung
 * ({@code *InTripCurrency}) – nur so lassen sich Optionen vergleichen. {@code position} ist die
 * gespeicherte Reihenfolge, {@code stay} die Unterbringung (#20).
 */
public record AccommodationOptionResponse(
        UUID id,
        UUID tripId,
        String name,
        String placeName,
        BigDecimal latitude,
        BigDecimal longitude,
        String link,
        BigDecimal amount,
        PriceUnit priceUnit,
        Integer nights,
        String currency,
        BigDecimal exchangeRate,
        String tripCurrency,
        BigDecimal pricePerNight,
        BigDecimal priceTotal,
        BigDecimal pricePerNightInTripCurrency,
        BigDecimal priceTotalInTripCurrency,
        LocalDate freeCancellationUntil,
        String cancellationTerms,
        Board board,
        String notes,
        int position,
        StayDetailsResponse stay,
        OptionStatus status,
        Instant createdAt) {

    public static AccommodationOptionResponse of(AccommodationOption o, String tripCurrency) {
        OptionPrice price = o.price();
        return new AccommodationOptionResponse(o.id(), o.tripId(), o.name(), o.placeName(), o.latitude(),
                o.longitude(), o.link(),
                price == null ? null : price.amount(),
                price == null ? null : price.unit(),
                price == null ? null : price.nights(),
                price == null ? null : price.currency(),
                price == null ? null : price.exchangeRate(),
                tripCurrency,
                price == null ? null : price.perNight(),
                price == null ? null : price.total(),
                price == null ? null : price.perNightInTripCurrency(),
                price == null ? null : price.totalInTripCurrency(),
                o.freeCancellationUntil(), o.cancellationTerms(), o.board(), o.notes(), o.position(),
                StayDetailsResponse.of(o.stay()), o.status(), o.createdAt());
    }
}
