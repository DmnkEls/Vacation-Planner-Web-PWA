# Strecke und Fahrzeit für Autofahrten (#78)

- **Liste und Detail:** Autofahrten zeigen Kilometer und reine Fahrzeit, mit Hinweis, wenn die geplante Dauer kürzer ist.
- **Karte:** Straßenverlauf statt gestrichelter Luftlinie, Orte von Autofahrten mit Auto-Symbol.
- **Formular:** Adressvorschläge für Start und Ziel. Sind beide bekannt, schlägt die App eine Ankunftszeit vor und
  übernimmt sie nur auf Tipp. Ohne gewählten Vorschlag bleibt der Ort Freitext, dann gibt es keine Route.
- **Behoben:** Beim Bearbeiten einer Strecke gingen die Koordinaten von Start und Ziel verloren.
- Neuer Endpunkt `GET /api/v1/driving-route`: Straßenkilometer, Fahrzeit und Verlauf zwischen zwei Orten.
- Quelle ist OSRM, bei einem Ausfall Valhalla ([ADR-0015](../adr/0015-externe-datenquellen.md)). Antwortet keiner,
  kommt die Luftlinie ohne Fahrzeit zurück.
- Die Fahrzeit gilt ohne Verkehr und ohne Pausen.
- Routen, die mehr als 5 km neben Start oder Ziel beginnen, gelten nicht: Die Dienste nehmen sonst die nächste Straße,
  auch auf einem anderen Kontinent.
- Ergebnisse bleiben 30 Tage im Speicher des Backends, die Luftlinie 15 Minuten. Höchstens eine Anfrage je Sekunde.
