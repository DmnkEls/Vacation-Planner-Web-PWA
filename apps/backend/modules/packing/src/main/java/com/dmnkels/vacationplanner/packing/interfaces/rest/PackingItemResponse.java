package com.dmnkels.vacationplanner.packing.interfaces.rest;

import java.util.UUID;

public record PackingItemResponse(UUID id, UUID tripId, String text, boolean checked) {
}
