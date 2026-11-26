# 0013. Offline-first mit Änderungswarteschlange

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Die App soll auch ohne Netz benutzbar sein (unterwegs, Ausland) und Änderungen später synchronisieren.

## Entscheidung

- Das Frontend cacht alle GET-Antworten (localStorage) und liefert sie offline aus.
- Änderungen mit lokaler Entsprechung (Packliste, Ausgaben, Einzahlungen, Trip bearbeiten) werden offline
  in eine Warteschlange gelegt, lokal in den Cache eingerechnet (Platzhalter-IDs `tmp-…`) und beim nächsten
  Online-Moment der Reihe nach gesendet. Platzhalter-IDs werden nach dem Anlegen durch echte ersetzt.
- Jede Änderung trägt einen `Idempotency-Key`; der Server (`IdempotencyFilter`) führt sie höchstens
  einmal aus (409 + `Idempotent-Replay` = bereits übernommen).
- Dauerhaft abgelehnte Änderungen (4xx) landen in einer Fehlerliste, die der Nutzer sieht.
- Nur online möglich: Trip anlegen/löschen, Einladungen, Rollen, Sparplan anlegen (Server vergibt IDs
  bzw. entscheidet über Rechte).

## Konsequenzen

- Konflikte lösen wir „letzter Schreiber gewinnt"; echte Zusammenführung bräuchte Versionierung (@Version).
- Salden und Ausgleich werden offline nicht neu berechnet, sondern erst nach der Synchronisation.
- Cache liegt im Browser-Speicher und wird beim Abmelden gelöscht.
