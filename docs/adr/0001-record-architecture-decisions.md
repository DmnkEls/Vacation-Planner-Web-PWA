# 0001. ADRs als Praxis einführen

- **Status:** Angenommen
- **Datum:** 2026-07-12
- **Entscheider:** Dominik

## Kontext

Dies ist ein Lernprojekt für Software-Architektur. Viele Entscheidungen (modularer
Monolith, NATS im Monolith, Teilen-ohne-Echtzeit, Spring Boot 4, Sealed Secrets …) haben
langfristige Konsequenzen und sind später schwer nachvollziehbar, wenn nur der Code
existiert. Ohne schriftliche Begründung droht „Knowledge Decay" und unbewusstes
Aufweichen der Architektur.

## Entscheidung

Wir führen **Architecture Decision Records (ADRs)** ein:

- ADRs leben in `docs/adr/`, fortlaufend nummeriert.
- Jede wesentliche Architektur-Entscheidung bekommt ein eigenes ADR **vor oder
  zeitgleich** zur Implementierung.
- Format: Kontext → Entscheidung → Alternativen → Konsequenzen (siehe `0000-template.md`).
- ADRs sind Teil der Code-Review: PRs, die Architektur berühren, verlinken das ADR.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **ADRs (gewählt)** | Leichtgewichtig, im Repo, versionskontrolliert, reviewbar | Disziplin nötig |
| Wiki/Confluence extern | „Schöner" formatiert | Entkoppelt vom Code, veraltet schnell |
| Keine Doku | kein Aufwand | Architektur nicht nachvollziehbar — für Lernprojekt unbrauchbar |

## Konsequenzen

- **Positiv:** Entscheidungen bleiben nachvollziehbar und reviewfähig; fördert
  architektonisches Denken.
- **Negativ / Risiken:** Mehraufwand pro Entscheidung; Gefahr, dass ADRs veralten, wenn
  Status nicht gepflegt wird.
- **Folgen:** PR-Template fordert ADR-Referenz bei Architektur-Änderungen; CI/Docs-Review
  prüft Drift.

## Referenzen

- Vorlage: [`0000-template.md`](0000-template.md)
- Michael Nygard: *Documenting Architecture Decisions*
