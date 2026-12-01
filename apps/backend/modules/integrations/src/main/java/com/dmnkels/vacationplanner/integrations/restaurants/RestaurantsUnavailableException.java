package com.dmnkels.vacationplanner.integrations.restaurants;

/** Es gibt weder einen frischen noch einen alten Eintrag, und der Dienst antwortet nicht → 503 mit Hinweis. */
public class RestaurantsUnavailableException extends RuntimeException {

    public RestaurantsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
