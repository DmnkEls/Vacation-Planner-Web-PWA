package com.dmnkels.vacationplanner.integrations.briefing;

import java.util.List;

/**
 * Reise-Briefing eines Landes (#118, Stufe 1 ohne LLM).
 *
 * @param facts    feste Daten aus {@link CountryFacts}; {@code null}, wenn die Tabelle das Land nicht kennt
 * @param sections ausgewählte Wikivoyage-Abschnitte (Sicherheit, Gesundheit, Respekt, Geld …) als Klartext
 * @param hint     Hinweis, wenn ein Teil fehlt (z. B. Wikivoyage nicht erreichbar)
 */
public record Briefing(
        String countryCode,
        String countryName,
        String currency,
        String currencyName,
        CountryFacts facts,
        List<Section> sections,
        Attribution wikivoyage,
        String hint) {

    public record Section(String title, String text) {
    }

    public record Attribution(String title, String language, String url, String license) {
    }
}
