# Wetter je Reisetag (#25)

Die Übersicht einer Reise hat jetzt den Bereich **Wetter je Reisetag**: ein Streifen mit einem Feld pro Tag –
Wochentag, Wettersymbol (eine Grafik, die auf jedem Gerät gleich aussieht), Höchst- und Tiefstwert,
Regenwahrscheinlichkeit (ab 30 %) – und darunter den **Stand der Daten**
(„heute 14:05 Uhr“, „vor 5 Min.“) mit **Aktualisieren**. Die Entscheidungen dahinter stehen in ADR-0022.

- **Wetter dort, wo der Tag stattfindet.** Liegt ein Tag im Aufenthalt einer Unterkunft, zeigt das Feld das Wetter
  der Unterkunft (gebucht vor Favoritin vor sonstigen, verworfene zählen nicht); alle anderen Tage das Wetter am
  Reiseziel. Unter dem Streifen steht, welche Unterkünfte berücksichtigt wurden.
- **Immer aktuell, aber nicht bei jedem Klick neu.** Das Backend fragt Open-Meteo je Ort nach dem 16-Tage-Fenster
  und hält es 15 Minuten; öffnet jemand die Übersicht erneut, kommt derselbe Stand. **Aktualisieren** holt neue
  Daten, auch mitten im Zeitfenster. Tage weiter als 16 Tage im Voraus zeigen „noch keine Vorhersage“.
- **Typisches Wetter für ferne Reisen.** Liegt kein Tag der Reise im Vorhersagefenster, zeigt die Karte die
  Mittelwerte derselben Kalendertage aus den letzten drei Jahren (tagsüber, nachts, Regentage) – deutlich als
  „Typisches Wetter“ bezeichnet und am Ort, an dem die meisten Tage liegen (meist die Unterkunft); die Vorhersage
  rückt von selbst nach, sobald die Reise näher kommt.
- **Dienst nicht erreichbar:** Es bleiben die zuletzt geladenen Werte mit einem sichtbaren Hinweis stehen; gab es
  noch nie welche, steht ein Hinweis mit **Erneut versuchen**. Unterkünfte, Fristen, Kosten und alles andere bleiben
  bedienbar.
- **Laufende und lange Reisen:** Eine Reise, die schon begonnen hat, listet ab heute; nach 31 Tagen ist Schluss,
  damit die Karte lesbar bleibt.
- **Endpunkte** (authentifiziert): `GET /api/v1/weather/daily?lat&lon&start&end[&refresh=true]` liefert je Ort
  `days` (Datum, Wettercode, min/max, Niederschlag in mm, Regenwahrscheinlichkeit in Prozent, Wind in km/h),
  `fetchedAt`, `stale`, `hint`, `timezone` und `horizonEnd`; `GET /api/v1/weather/climate?lat&lon&start&end`
  liefert die Mittelwerte (`avgMaxC`, `avgMinC`, `rainyDays`, `years`, `totalDays`). Ungültige Koordinaten oder
  Zeiträume antworten 422, ein Dienst ohne jeden Stand 503 (ProblemDetail). `GET /api/v1/weather` (aktuell)
  bleibt.
- **Konfiguration:** `APP_OPEN_METEO_BASE_URL` und `APP_OPEN_METEO_ARCHIVE_BASE_URL` (Standard die öffentlichen
  Open-Meteo-Server) sowie `APP_INTEGRATIONS_USER_AGENT`. Die Ortssuche beim Anlegen einer Reise fragt weiter
  direkt aus dem Browser.
- **Quelle ausgewiesen:** „Wetterdaten: Open-Meteo“ unter der Karte.

**Noch offen:** Unwetterwarnungen (#16) sind nicht Teil dieses Schritts; feinere Orte als die Unterkunft folgen mit
den Aktivitäten (#23).
