package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.Board;
import com.dmnkels.vacationplanner.accommodation.domain.PriceUnit;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Details einer Unterkunfts-Option, wie sie angelegt oder ersetzt werden (ohne Status und Position). */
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
        String notes,
        StayDetails stay) {

    public AccommodationOptionInput {
        placeName = blankToNull(placeName);
        link = blankToNull(link);
        cancellationTerms = blankToNull(cancellationTerms);
        notes = blankToNull(notes);
        stay = stay == null ? StayDetails.NONE : stay;
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
