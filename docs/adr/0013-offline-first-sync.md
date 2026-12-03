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
  einmal aus. Eine Wiederholung bekommt **die ursprüngliche Antwort** (Status und Body) mit
  `Idempotent-Replay: true` – so erfährt der Client die echte ID auch dann, wenn die erste Antwort unterwegs
  verloren ging (#74). Läuft die erste Anfrage noch, antwortet der Server mit 409 + `Retry-After` (ohne
  Replay-Header); die Änderung bleibt in der Warteschlange. Der Key gehört zu genau einer Anfrage (Nutzer,
  Methode, Pfad), sonst 422.
- **Offline-Start (#73):** Ohne Netz (oder wenn Keycloak nicht erreichbar ist) startet die App aus dem Cache,
  sofern ein Nutzer (`/api/v1/me`) gespeichert ist: lesen und vormerken ja, gesendet wird erst nach der
  Anmeldung. Kommt das Netz zurück, bittet die App um Anmeldung (Seite lädt neu, check-sso).
- Dauerhaft abgelehnte Änderungen (4xx) landen in einer Fehlerliste, die der Nutzer sieht.
- Nur online möglich: Trip anlegen/löschen, Einladungen, Rollen, Sparplan anlegen (Server vergibt IDs
  bzw. entscheidet über Rechte).

## Konsequenzen

- Konflikte lösen wir „letzter Schreiber gewinnt"; echte Zusammenführung bräuchte Versionierung (@Version).
- Salden und Ausgleich werden offline nicht neu berechnet, sondern erst nach der Synchronisation.
- Cache und Warteschlange liegen in **IndexedDB** (seit #76, vorher localStorage mit ~5 MB). Der Client liest
  synchron aus dem Arbeitsspeicher; `initStorage()` lädt beim Start, Schreiben geht im Hintergrund nach
  IndexedDB. Alte Einträge aus localStorage werden einmalig übernommen. Ohne IndexedDB bleibt localStorage.
- Cache liegt im Browser-Speicher und wird beim Abmelden gelöscht. Warten noch Änderungen, sendet die App sie
  vorher; klappt das nicht, fragt sie nach, bevor sie verworfen werden (#75).
