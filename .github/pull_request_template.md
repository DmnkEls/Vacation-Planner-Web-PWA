<!--
  Pull-Request-Template
  Pflichtfelder sind mit (Pflicht) markiert. Der „Warum"-Teil ist der wichtigste.
  ADRs/Issues verlinken, Screenshots bei UI-Änderungen beilegen.
-->

## Zusammenfassung (Pflicht)

<!-- 1–3 Sätze: WAS wird geändert? -->

## Warum? (Pflicht)

<!-- Motivation / Problem. Welche Alternativen wurden betrachtet und warum verworfen?
     Bei Architektur-Entscheidungen auf eine ADR verlinken. -->

## Was geändert wird (Pflicht)

<!-- Stichpunktartig. Bitte nach Bereich gruppieren (backend / frontend / infra / docs). -->

-

## Wie getestet (Pflicht)

<!-- z.B. Unit-Tests, Integration (Testcontainers), E2E (Playwright), manuelle Schritte.
     Bei Bugfixes: Repro-Schritte des ursprünglichen Fehlers. -->

- [ ]

## Screenshots / Recordings

<!-- Bei UI-Änderungen: Before/After, GIF. Sonst Bereich löschen. -->

## Breaking Changes & Migration

- [ ] Keine Breaking Changes
- [ ] Breaking Changes — Migrationsschritte unten dokumentiert

<!-- Falls Breaking: Welche Schritte sind nötig? Flyway-Skript? Config-Anpassung? -->

## Checkliste (Pflicht)

- [ ] PR-Titel beginnt mit `feat:`, `fix:`, `docs:` … (wird beim Squash-Merge zur Commit-Nachricht)
- [ ] „Warum"-Sektion ausgefüllt
- [ ] Tests geschrieben/angepasst und grün
- [ ] ArchUnit-Regeln geprüft (keine neue Quer-Modul-Abhängigkeit)
- [ ] OpenAPI/Docs aktualisiert (Drift vermieden)
- [ ] Modul-README / ADR aktualisiert, falls Architektur berührt

## Referenzen

<!-- Verlinkte Issues, ADRs, Tickets. z.B. Closes #123, siehe docs/adr/0007-... -->
