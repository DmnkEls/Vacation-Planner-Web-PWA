package com.dmnkels.vacationplanner.integrations.weather;

/** Wird vom WeatherController in HTTP 503 (Service Unavailable) übersetzt. */
public class WeatherUnavailableException extends RuntimeException {

    public WeatherUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
