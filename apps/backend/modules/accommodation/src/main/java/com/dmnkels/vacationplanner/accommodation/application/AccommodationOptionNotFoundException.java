package com.dmnkels.vacationplanner.accommodation.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;

import java.util.UUID;

public class AccommodationOptionNotFoundException extends NotFoundException {

    public AccommodationOptionNotFoundException(UUID optionId) {
        super("Unterkunfts-Option nicht gefunden: " + optionId);
    }
}
