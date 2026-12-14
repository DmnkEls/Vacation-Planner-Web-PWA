package com.dmnkels.vacationplanner.integrations.transfers;

/**
 * Eine Möglichkeit, vom Ankunftsort zur Unterkunft zu kommen (#212). Die Zeit ist eine Schätzung aus der
 * Luftlinie; ein Preis wird nur angegeben, wenn er aus einer genannten Quelle stammt – sonst bleibt er leer.
 *
 * @param mode     WALK, TAXI oder TRANSIT
 * @param minutes  geschätzte Dauer
 * @param meters   Luftlinie zwischen Ankunftsort und Unterkunft
 * @param note     Hinweis, was die Schätzung nicht weiß (Fahrplan, Preis, Wartezeit)
 * @param mapsUrl  Link zur Routenplanung bei Google Maps (nur ein Link, keine Abfrage)
 */
public record TransferOption(String mode, int minutes, int meters, String note, String mapsUrl) {
}
