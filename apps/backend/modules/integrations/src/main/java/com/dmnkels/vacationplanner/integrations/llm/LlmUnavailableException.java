package com.dmnkels.vacationplanner.integrations.llm;

/**
 * Das Sprachmodell hat nicht geantwortet (nicht erreichbar, Zeitlimit, Serverfehler) – im Unterschied zu „hat geantwortet,
 * aber nichts Brauchbares geliefert“. Nur wer den Unterschied braucht (z. B. der Buchungsimport, der sonst fälschlich
 * „Keine Buchung erkannt“ meldet), ruft {@link TextUnderstanding#structuredOrFail} auf.
 */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
