# 0007. Zugriffsprüfung über den Port TripAccess

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Module dürfen sich nicht gegenseitig kennen (ADR-0002), brauchen aber die Rolle eines Nutzers in einem Trip. Vorher wurde nicht geprüft, ob ein Nutzer zum Trip gehört (IDOR).

## Entscheidung

common definiert den Port TripAccess (roleOf, tripIdsOf, grantOwner, requireView/Edit/Owner). collaboration implementiert ihn; alle Controller prüfen damit. Fremde Trips liefern 404, fehlende Rechte 403.

## Konsequenzen

Zugriffsschutz modulübergreifend einheitlich; ArchUnit erzwingt die Isolation.
