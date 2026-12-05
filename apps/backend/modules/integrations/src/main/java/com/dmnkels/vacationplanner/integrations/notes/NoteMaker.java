package com.dmnkels.vacationplanner.integrations.notes;

import tools.jackson.databind.JsonNode;

import java.util.Optional;

/**
 * Eine Art von Nachtauftrag (#108): aus der gespeicherten Eingabe ein geprüftes Ergebnis machen. Leer heißt
 * „nichts Brauchbares“ – der Auftrag wird dann nicht wiederholt, bis er veraltet.
 */
public interface NoteMaker {

    String kind();

    Optional<JsonNode> make(JsonNode input);
}
