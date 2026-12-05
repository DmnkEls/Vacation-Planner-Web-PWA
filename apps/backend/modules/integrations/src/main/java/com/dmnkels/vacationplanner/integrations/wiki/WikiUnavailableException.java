package com.dmnkels.vacationplanner.integrations.wiki;

/** Wikidata oder Wikipedia antworten gerade nicht. */
public class WikiUnavailableException extends RuntimeException {

    public WikiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
