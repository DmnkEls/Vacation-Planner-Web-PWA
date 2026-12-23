# Strecke und Fahrzeit für Autofahrten (#78)

- Neuer Endpunkt `GET /api/v1/driving-route`: Straßenkilometer, Fahrzeit und Verlauf zwischen zwei Orten.
- Quelle ist OSRM, bei einem Ausfall Valhalla ([ADR-0015](../adr/0015-externe-datenquellen.md)). Antwortet keiner,
  kommt die Luftlinie ohne Fahrzeit zurück.
- Die Fahrzeit gilt ohne Verkehr und ohne Pausen.
- Routen, die mehr als 5 km neben Start oder Ziel beginnen, gelten nicht: Die Dienste nehmen sonst die nächste Straße,
  auch auf einem anderen Kontinent.
- Ergebnisse bleiben 30 Tage im Speicher des Backends, die Luftlinie 15 Minuten. Höchstens eine Anfrage je Sekunde.
