# Orte in der Nähe vorab holen

Restaurants und Orte für Unternehmungen kommen von OpenStreetMap (Overpass); die erste Abfrage je Ort dauert bis zu
25 Sekunden und scheitert manchmal. Sie werden deshalb schon vorab in den Zwischenspeicher (Datenbank) geholt:

- Ein Hintergrundlauf (alle 20 Minuten) geht über alle Reisen, die nicht vorbei sind, und holt Restaurants (1 km) und
  Orte (2 km) für das **Reiseziel** und für jede **Unterkunft in der Planung** (verworfene nicht).
  Die Umkreise entsprechen den Standardwerten der App. Wer die Liste öffnet, bekommt sie sofort und filtert nur noch.
- Fehlt ein Eintrag, wird er geholt. Ein veralteter (älter als 24 h) wird nur für Reisen erneuert, die in den nächsten
  30 Tagen beginnen oder laufen; für ferne Reisen genügt das einmalige Holen.
- Zurückhaltend gegenüber dem freien Dienst: höchstens 6 Abfragen je Lauf, eine nach der anderen, bei Fehlern greift
  die bestehende Sperre von 5 Minuten.
- Neuer Port `TripPlaces` (common), umgesetzt von `accommodation`; `integrations` kennt die Unterkünfte nicht direkt.
- Einstellbar: `APP_PREFETCH_ENABLED`, `APP_PREFETCH_INTERVAL`, `APP_PREFETCH_MAX_PER_RUN`, `APP_PREFETCH_REFRESH_WITHIN_DAYS`.

Schon vorher gecacht: Wetter (15 Minuten), Klima (1 Tag), Ortsnamen-Übersetzung (seit #164).
