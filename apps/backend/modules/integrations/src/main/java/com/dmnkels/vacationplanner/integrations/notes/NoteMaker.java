package com.dmnkels.vacationplanner.integrations.notes;

import tools.jackson.databind.JsonNode;

import java.util.Optional;

/**
 * Eine Art von Hintergrundauftrag (#108): aus der gespeicherten Eingabe ein geprüftes Ergebnis machen. Leer heißt
 * „nichts Brauchbares“. Wer gerade nicht fragen kann (Wikipedia oder Sprachmodell antworten nicht), wirft
 * {@code WikiUnavailableException} oder {@code LlmUnavailableException}: Dann bleibt der Auftrag offen.
 */
public interface NoteMaker {

    String kind();

    /** Ob das Sprachmodell gebraucht wird. Alles andere wartet nicht darauf und geht auch ohne Modell. */
    default boolean needsModel() {
        return true;
    }

    Optional<JsonNode> make(JsonNode input);
}
