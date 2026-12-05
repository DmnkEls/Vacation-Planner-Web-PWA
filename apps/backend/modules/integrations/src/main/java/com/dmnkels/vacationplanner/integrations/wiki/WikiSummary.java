package com.dmnkels.vacationplanner.integrations.wiki;

/**
 * Steckbrief-Text eines Orts aus Wikipedia (#117), gefunden über seine Wikidata-Kennung.
 *
 * @param extract   die ersten Sätze des Artikels (höchstens {@value WikiService#MAX_EXTRACT} Zeichen, an Satzende gekürzt)
 * @param language  Sprache des Artikels ({@code de} bevorzugt, sonst {@code en})
 * @param languages in wie vielen Wikipedia-Sprachen es einen Artikel gibt – ein nachvollziehbares Maß für Bekanntheit
 * @param license   Lizenz des Textes; die App nennt sie mit Link zum Artikel
 */
public record WikiSummary(
        String wikidata,
        String title,
        String extract,
        String language,
        String url,
        int languages,
        String license) {
}
