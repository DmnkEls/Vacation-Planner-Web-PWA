package com.dmnkels.vacationplanner.integrations.exchange;

/** Kein Tageskurs zu bekommen: weder die EZB erreichbar noch ein früherer Stand im Speicher. */
public class ExchangeRatesUnavailableException extends RuntimeException {

    public ExchangeRatesUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
