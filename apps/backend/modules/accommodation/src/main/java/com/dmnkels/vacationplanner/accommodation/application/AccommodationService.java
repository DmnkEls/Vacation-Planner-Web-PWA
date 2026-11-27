package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOption;
import com.dmnkels.vacationplanner.accommodation.domain.AccommodationOptionRepository;
import com.dmnkels.vacationplanner.accommodation.domain.OptionPrice;
import com.dmnkels.vacationplanner.accommodation.domain.OptionStatus;
import com.dmnkels.vacationplanner.common.domain.TripBookingItems;
import com.dmnkels.vacationplanner.common.domain.TripCurrencies;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Unterkunfts-Optionen einer Reise (#19): sammeln, vergleichen, auswählen.
 *
 * <p>Jede Änderung nennt die tripId mit – eine Option aus einer anderen Reise gilt als „nicht
 * vorhanden“ (schützt vor ID-Raten, ADR-0007). Gebuchte Optionen sind die Unterkunft der Reise:
 * sie zählen über {@link TripBookingItems} für den Status „gebucht“ der Reise und lassen sich
 * nicht löschen, solange sie gebucht sind.
 */
@Service
public class AccommodationService implements TripBookingItems {

    /**Mehr als 50 Unterkünfte sieht sich niemand an – danach heißt es: zuerst verwerfen. */
    static final int MAX_OPTIONS_PER_TRIP = 50;

    private final AccommodationOptionRepository options;
    private final TripCurrencies trips;

    public AccommodationService(AccommodationOptionRepository options, TripCurrencies trips) {
        this.options = options;
        this.trips = trips;
    }

    @Transactional
    public AccommodationOption add(UUID tripId, AccommodationOptionInput in) {
        if (options.countByTripId(tripId) >= MAX_OPTIONS_PER_TRIP) {
            throw new IllegalStateException("Mehr als " + MAX_OPTIONS_PER_TRIP
                    + " Unterkunfts-Optionen passen nicht an eine Reise – verwirf zuerst eine.");
        }
        return options.save(new AccommodationOption(UUID.randomUUID(), tripId, in.name(), in.placeName(),
                in.latitude(), in.longitude(), in.link(), priced(tripId, in), in.freeCancellationUntil(),
                in.cancellationTerms(), in.board(), in.notes(), OptionStatus.WATCHING, Instant.now()));
    }

    @Transactional(readOnly = true)
    public List<AccommodationOption> list(UUID tripId) {
        return options.findByTripId(tripId);
    }

    /** Ersetzt alle Details; Status und Anlegezeitpunkt bleiben. */
    @Transactional
    public AccommodationOption update(UUID tripId, UUID optionId, AccommodationOptionInput in) {
        AccommodationOption current = load(tripId, optionId);
        return options.save(new AccommodationOption(current.id(), current.tripId(), in.name(), in.placeName(),
                in.latitude(), in.longitude(), in.link(), priced(tripId, in), in.freeCancellationUntil(),
                in.cancellationTerms(), in.board(), in.notes(), current.status(), current.createdAt()));
    }

    /** Jeder Wechsel ist erlaubt – auch zurück von „gebucht“, etwa nach einer Stornierung. */
    @Transactional
    public AccommodationOption changeStatus(UUID tripId, UUID optionId, OptionStatus target) {
        return options.save(load(tripId, optionId).withStatus(target));
    }

    @Transactional
    public void remove(UUID tripId, UUID optionId) {
        AccommodationOption option = load(tripId, optionId);
        if (option.isBooked()) {
            throw new IllegalStateException("Diese Unterkunft ist gebucht und gehört damit zur Reise – "
                    + "zum Löschen zuerst den Status ändern (z. B. „verworfen“ nach einer Stornierung).");
        }
        options.deleteById(option.id());
    }

    /** Räumt die Optionen eines gelöschten Trips auf (idempotent). */
    @Transactional
    public void deleteByTrip(UUID tripId) {
        options.deleteByTripId(tripId);
    }

    /** Gebuchte Optionen sind die Unterkünfte der Reise (Port für den Status „gebucht“, #15). */
    @Override
    @Transactional(readOnly = true)
    public long countAccommodations(UUID tripId) {
        return options.countBookedByTripId(tripId);
    }

    @Override
    public long countRoutes(UUID tripId) {
        return 0;
    }

    /** Preis prüfen und an die Reiserwährung binden (fehlende Währung = Reiserwährung). */
    private OptionPrice priced(UUID tripId, AccommodationOptionInput in) {
        String tripCurrency = trips.currencyOfOrDefault(tripId);
        return OptionPrice.of(in.amount(), in.priceUnit(), in.nights(), in.currency(), in.exchangeRate())
                .inTripCurrency(tripCurrency);
    }

    private AccommodationOption load(UUID tripId, UUID optionId) {
        return options.findById(optionId)
                .filter(o -> o.tripId().equals(tripId))
                .orElseThrow(() -> new AccommodationOptionNotFoundException(optionId));
    }
}
