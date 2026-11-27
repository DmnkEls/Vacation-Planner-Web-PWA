package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Details einer Unterkunfts-Option, wie sie angelegt oder ersetzt werden (ohne Status). */
public record AccommodationOptionInput(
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
        LocalDate freeCancellationUntil,
        String cancellationTerms,
        Board board,
        String notes) {

    public AccommodationOptionInput {
        placeName = blankToNull(placeName);
        link = blankToNull(link);
        cancellationTerms = blankToNull(cancellationTerms);
        notes = blankToNull(notes);
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
