# Buchung importieren – Etappe 1: Flug und Unterkunft (#114)

- **Teilen an die App:** In Android ist der Vacation Planner (als App installiert) ein Ziel im „Teilen“-Menü – für
  Mail-Text, PDF, Screenshot oder Foto. Alternativ unter **Mehr → Buchung importieren** Datei wählen oder Text einfügen.
- **Asynchron mit Push:** Die App sagt sofort „wird ausgewertet“, das Backend arbeitet gleich im Hintergrund weiter und
  schickt eine Push-Nachricht: eingetragen, ohne passende Reise oder nicht lesbar.
- **Auslesen:** PDF mit Text über PDFBox, Scans und Fotos über Tesseract (deutsch und englisch, im Backend-Image).
  Daten, Uhrzeiten, Beträge, Flughafen-Codes, Flug- und Buchungsnummern finden feste Regeln; das Sprachmodell ordnet nur
  zu (Hin/Rück, Check-in/-out, Gesamtpreis) und darf ausschließlich auf gefundene Werte zeigen. Namen und Adressen
  übernimmt der Code nur, wenn sie wörtlich im Text stehen. Ohne Sprachmodell klappt der eindeutige Einzelflug.
- **Eintragen:** Flüge als Strecken (Ortszeiten über die Zeitzone des Flughafens), Unterkunft als gebuchte Unterkunft,
  Preis mit Kurs zur Reisewährung. Die Reise ergibt sich aus dem Datum oder wird vorgegeben; sonst fragt die App.
- **Zu prüfen:** Importierte Einträge stehen oben in Übersicht, Strecken und Unterkunft mit „Passt“. Aus Scans:
  „Zahlen besonders prüfen“. Dieselbe Buchung zweimal teilen legt nichts doppelt an.
- Die hochgeladene Datei wird nach der Auswertung gelöscht; der erkannte Text bleibt ein halbes Jahr.

## Außerdem in diesem PR

- **Verständliche Fehlertexte:** Statt „Fehler 502“ erklärt die App, was los ist (z. B. „Der Server ist gerade nicht
  erreichbar – vermutlich startet er nach einem Update neu“). Eigene Texte des Servers haben Vorrang, technische
  Meldungen bei Serverfehlern werden nicht mehr gezeigt.
- **Updates ohne Neustart:** Die PWA sucht stündlich und bei jedem Zurückholen in den Vordergrund nach einer neuen
  Version und lädt sie gleich.
- README überarbeitet, ADR-0028 (Sprachmodell nur zum Zuordnen).
