# 0004. Collaboration: Teilen ohne Echtzeit

- **Status:** Vorgeschlagen
- **Datum:** 2026-11-26
- **Entscheider:** DmnkEls

## Kontext

Trips werden mit anderen geteilt (Rollen OWNER/EDITOR/VIEWER). Echtzeit-Editing wäre aufwendig (WebSocket/CRDT).

## Entscheidung

Teilen über Rollen und REST; kein WebSocket, kein CRDT. Gleichzeitige Änderungen lösen wir später über optimistisches Locking.

## Konsequenzen

Einfach und robust; parallele Bearbeitung kann zu Last-Write-Wins führen, bis @Version (ADR-0011) eingeführt ist.
