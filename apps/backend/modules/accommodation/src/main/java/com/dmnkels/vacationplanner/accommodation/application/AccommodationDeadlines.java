package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.StayDetails;
import com.dmnkels.vacationplanner.common.domain.TripDeadlines;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Meldet die Termine der gebuchten Unterkünfte an die Fristenliste (#22): Ende der kostenlosen Stornierung (mit dem
 * Gesamtpreis als Betrag, der auf dem Spiel steht) und Check-in. Was nicht gespeichert ist, wird nicht gemeldet;
 * Optionen ohne Buchung gehören nicht in die Fristenliste. An- und Restzahlung melden hier keine Fristen (Review zu
 * PR #56): Zahlungen sind Kostenpositionen im Budget und kommen über {@code BudgetDeadlines} – so steht eine
 * Anzahlung nur einmal in der Liste.
 */
@Component
public class AccommodationDeadlines implements TripDeadlines {

    public static final String CANCELLATION = "ACCOMMODATION_CANCELLATION";
    public static final String CHECKIN = "ACCOMMODATION_CHECKIN";

    private final AccommodationOptionRepository options;

    public AccommodationDeadlines(AccommodationOptionRepository options) {
        this.options = options;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripDeadline> deadlinesOf(UUID tripId) {
        List<TripDeadline> deadlines = new ArrayList<>();
        for (AccommodationOption option : options.findByTripId(tripId)) {
            if (!option.isBooked()) {
                continue;
            }
            StayDetails stay = option.stay();
            OptionPrice price = option.price();
            if (option.freeCancellationUntil() != null) {
                deadlines.add(new TripDeadline(option.freeCancellationUntil(), CANCELLATION, option.id(),
                        option.name(), money(price == null ? null : price.totalInTripCurrency()), null));
            }
            if (stay.checkInDate() != null) {
                deadlines.add(new TripDeadline(stay.checkInDate(), CHECKIN, option.id(), option.name(), null, null));
            }
        }
        deadlines.sort(Comparator.comparing(TripDeadline::dueOn).thenComparing(TripDeadline::kind));
        return deadlines;
    }

    /** Beträge in Reiserwährung mit zwei Nachkommastellen, wie das Budget sie meldet. */
    private static BigDecimal money(BigDecimal amount) {
        return amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP);
    }
}
