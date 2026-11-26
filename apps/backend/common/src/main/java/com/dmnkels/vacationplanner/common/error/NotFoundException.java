package com.dmnkels.vacationplanner.common.error;

/** Basis für „Ressource nicht gefunden (oder nicht sichtbar)" → HTTP 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
