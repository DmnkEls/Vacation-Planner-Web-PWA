package com.dmnkels.vacationplanner.integrations.briefing;

/** Das Land zum Ort ließ sich nicht bestimmen (OpenStreetMap nicht erreichbar). */
public class BriefingUnavailableException extends RuntimeException {

    public BriefingUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
