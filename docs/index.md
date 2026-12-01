# Vacation Planner

Willkommen in der Architektur-Doku des **Vacation Planner** — eines Lernprojekts für
Software-Architektur: eine Plattform zur **Urlaubsplanung** mit Budget, **automatischem
Sparplan**, **Kosten-Teilung**, Unterkunft & Aktivitäten, An- und Abreise, Packlisten und Wetter-/POI-Daten.

## Design-Prinzipien (Kurzfassung)

- **Modularer Monolith** — Bounded Contexts = Maven-Module mit je eigenem DB-Schema.
- **Event-Driven Seams** — Module kommunizieren über Domain-Events (Outbox), nicht direkt.
- **Teilen ohne Echtzeit** — bewusst kein Live-Co-Editing im MVP (kein WebSocket/CRDT).
- **Dokumentation zuerst** — jede Entscheidung wird als [ADR](adr/README.md) festgehalten.

👉 Starte mit der [Architektur-Übersicht](architecture/overview.md).
