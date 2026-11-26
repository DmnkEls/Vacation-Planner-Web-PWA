# 0008. Owner-Rolle synchron statt per Event

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Der Organisator bekam seine OWNER-Rolle über ein Event. Bei Verlust oder Verzögerung war der Trip für ihn unzugänglich.

## Entscheidung

TripService ruft beim Anlegen grantOwner im Port TripAccess synchron in derselben Transaktion auf.

## Konsequenzen

Kein Race, keine verlorene Rolle; Trips und Teilnehmer sind bei der Anlage konsistent.
