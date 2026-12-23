package com.dmnkels.vacationplanner.integrations.llm;

import tools.jackson.databind.JsonNode;

import java.util.Optional;

/**
 * Text verstehen per Sprachmodell (#46, #108) – der einzige Ort, an dem die Fachlogik ein LLM berührt. Dahinter
 * steckt heute Ollama mit qwen3.5:4b auf dem NAS; ein anderes Modell oder ein anderer Anbieter ist nur eine andere
 * Implementierung. Das LLM liefert ausschließlich JSON nach Schema; was davon gilt, entscheidet der aufrufende Code
 * (erlaubte Werte, Abgleich mit harten Fakten). Harte Fakten kommen nie von hier.
 *
 * <p>Nur für Nachtläufe: Eine Antwort dauert auf dem NAS Minuten.
 */
public interface TextUnderstanding {

    /** Eine Aufgabe: Systemrolle, Eingabe, JSON-Schema der Antwort und Obergrenze der Antwortlänge. */
    record Task(String system, String prompt, JsonNode schema, int maxTokens) {
    }

    /** {@code false}, wenn kein Modell eingerichtet ist ({@code app.llm.enabled=false}) – dann gar nicht erst fragen. */
    boolean available();

    /** Antwort als JSON-Objekt; leer, wenn das Modell nichts Brauchbares liefert oder nicht erreichbar ist. */
    Optional<JsonNode> structured(Task task);

    /**
     * Wie {@link #structured}, aber wirft {@link LlmUnavailableException}, wenn das Modell gar nicht geantwortet hat
     * (nicht erreichbar, Zeitlimit). Leer bleibt nur, wenn es geantwortet hat, die Antwort aber nichts taugt.
     */
    default Optional<JsonNode> structuredOrFail(Task task) throws LlmUnavailableException {
        return structured(task);
    }
}
