package com.dmnkels.vacationplanner.common.error;

/** Nutzer sieht die Ressource, darf die Aktion aber nicht ausführen → HTTP 403. */
public class ForbiddenOperationException extends RuntimeException {

    public ForbiddenOperationException(String message) {
        super(message);
    }
}
