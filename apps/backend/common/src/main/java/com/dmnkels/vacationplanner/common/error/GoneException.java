package com.dmnkels.vacationplanner.common.error;

/** Die Ressource gab es, ist aber nicht mehr verfügbar (z. B. abgelaufene Einladung) → HTTP 410. */
public class GoneException extends RuntimeException {
    public GoneException(String message) {
        super(message);
    }
}
