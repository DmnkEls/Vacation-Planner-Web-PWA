# Restaurants in der Nähe der Unterkunft (#24)

Das Detail-Blatt einer Unterkunftsoption mit Koordinaten hat jetzt den Bereich **Restaurants in der Nähe**: eine nach
Luftlinie sortierte Liste von Restaurants, Imbissen und Cafés rund um die Unterkunft aus OpenStreetMap, mit Küche,
Entfernung, Öffnungszeiten, Adresse und einem Link zur Karte. Die Liste ist ein Vorschlag zum Stöbern – nichts davon
wird in der Reise gespeichert. Die Entscheidungen dahinter stehen in ADR-0021.

- **Umkreis einstellbar** (500 m, 1 km, 2 km, 5 km; Standard 1 km), **Filter nach Küche** (nur die Küchen, die es in der
  Liste gerade gibt, alphabetisch wie im Wörterbuch) und **„Nur jetzt geöffnete“**. „Jetzt“ meint die Uhrzeit am
  Reiseziel; die Zeitzone am Ort liefert Open-Meteo. Lässt sich ein Öffnungszeiten-Eintrag nicht auswerten, steht
  „Keine Öffnungszeiten erfasst“ – das heißt unbekannt, nicht zu. Mit einem aktivierten Offen-Filter zählen solche
  Betriebe als nicht offen.
- **Erster Aufruf dauert, danach nicht mehr.** Die öffentliche Overpass-Instanz braucht für einen Umkreis oft eine
  halbe bis eine Minute. Das Backend fragt sie deshalb im Hintergrund und antwortet vorher mit
  `status: "loading"`; das Frontend zeigt einen Ladehinweis und fragt alle drei Sekunden erneut (`retryAfterSeconds`).
  Das Ergebnis bleibt **einen Tag** in der Datenbank (`integrations.overpass_cache`, je Umkreis und gerundete
  Koordinaten): dieselbe Anfrage am selben Tag erreicht den Dienst kein zweites Mal. Einträge verschwinden nach
  30 Tagen.
- **Dienst nicht erreichbar:** Gibt es einen Eintrag vom Vortag, kommt der mit einem sichtbaren Hinweis („Letzter Stand
  vom …“) und wird nebenbei versucht zu erneuern. Gibt es nichts, steht unter der Überschrift ein Hinweis mit
  **Erneut versuchen** – Unterkünfte, Fristen, Kosten und alles andere bleiben bedienbar. Nach einem Fehlversuch fragt
  das Backend für fünf Minuten nicht erneut (sonst würde jeder Klick den toten Dienst erneut belasten).
- **Quelle ausgewiesen:** Unter der Liste stehen „© OpenStreetMap-Mitwirkende“, die Lizenz (ODbL) mit Link zur
  Lizenzseite und der Abrufzeitpunkt; dieselbe Herkunft steht in der API-Antwort (`source`).
- **Endpunkt** `GET /api/v1/restaurants?lat&lon&radius[&cuisine][&open]` (authentifiziert): Antwort mit `status`
  (`loading` oder `ready`), `stale`, `refreshing`, `fetchedAt`, `zone`, `localTime`, `items` (je OSM-Id, Name, Art,
  Küchen, Entfernung in Metern, Öffnungszeiten als Text, `openNow` als Wahr/Falsch/unbekannt, Karten-Link, Koordinaten,
  Adresse) und `source`. Ungültige Koordinaten oder ein Umkreis außerhalb von 100 bis 5000 Metern antworten 422,
  fehlende Parameter 400, ein Dienst ohne jeden Stand 503 (ProblemDetail). Es werden höchstens 100 Treffer ausgeliefert.
- **Konfiguration:** `APP_OVERPASS_BASE_URL` (Standard `https://overpass-api.de/api/interpreter`),
  `APP_OVERPASS_FALLBACK_URL` (optional, ein zweiter Server nach einem Fehler) und `APP_INTEGRATIONS_USER_AGENT`.

**Noch offen:** Ein Restaurant als Aktivität oder Idee für einen Tag übernehmen setzt das Modul `activities` voraus,
das erst mit #23 entsteht – dieser Teil von #24 folgt dort.
