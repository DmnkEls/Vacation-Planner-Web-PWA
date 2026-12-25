package com.dmnkels.vacationplanner.integrations.briefing;

import java.util.List;

/**
 * Reise-Briefing eines Landes (#118, Stufe 1 ohne LLM).
 *
 * @param facts    feste Daten aus {@link CountryFacts}; {@code null}, wenn die Tabelle das Land nicht kennt
 * @param sections ausgewählte Wikivoyage-Abschnitte (Sicherheit, Gesundheit, Respekt, Geld …) als Klartext
 * @param hint     Hinweis, wenn ein Teil fehlt (z. B. Wikivoyage nicht erreichbar)
 * @param rules    bis zu fünf Verhaltensregeln im Wortlaut von Wikivoyage (#113); {@code null}, wenn der Artikel keine nennt
 */
public record Briefing(
        String countryCode,
        String countryName,
        String currency,
        String currencyName,
        CountryFacts facts,
        List<Section> sections,
        Attribution wikivoyage,
        String hint,
        Rules rules) {

    /** {@code items}: ganze Sätze aus dem Artikel; {@code status} ist immer OK. */
    public record Rules(String status, List<String> items, String sourceUrl) {
    }

    public record Section(String title, String text) {
    }

    public record Attribution(String title, String language, String url, String license) {
    }
}
