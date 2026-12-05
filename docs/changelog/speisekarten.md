# Speisekarten und Preiskategorie (#116)

- Restaurants mit Website werden nachts ausgewertet: Die App sucht die Speisekarte (Seite oder PDF), erkennt die
  Preise und zeigt danach z. B. „Hauptgerichte um 16,50 € · €€“ mit Link zur Karte. Preise bleiben in Ortswährung.
- Die nächsten 15 Lokale einer Unterkunft werden automatisch vorgemerkt, jedes weitere per „Speisekarte heute
  Nacht auswerten“.
- Neuer Filter „Preis bis €/€€/€€€“; Lokale ohne ausgewertete Karte sind dabei ausgeblendet.
- Grenzen: Karten nur als Bild bleiben ohne Preis; Websites, die das Auslesen per robots.txt verbieten, werden
  nicht abgerufen. Adressen im eigenen Netz ruft der Server grundsätzlich nicht ab.
