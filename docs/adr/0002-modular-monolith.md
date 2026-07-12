# 0002. Modularer Monolith statt Microservices

- **Status:** Angenommen
- **Datum:** 2026-07-12
- **Entscheider:** Dominik

## Kontext

Das Projekt ist ein Lernvorhaben für Software-Architektur. Klassische Versuchung:
direkt auf verteilte Microservices zu setzen. Für eine neue Domain mit noch
unbekannten Anforderungen bedeutet das aber hohen Betriebs-Overhead (Netzwerk,
Tracing, Deployment pro Service, Datenkonsistenz) bei unklarem Nutzen.

## Entscheidung

Wir bauen einen **modularen Monolithen**: ein Spring-Boot-Deployment mit klar
getrennten Bounded Contexts als Maven-Module. Jedes Modul hat

- eigene Schichten `domain / application / infrastructure / interfaces`,
- ein **eigenes DB-Schema** (schema-per-module),
- **keine Quer-Abhängigkeiten** außer über Domain-Events / abstrakte Ports.

## Alternativen (betrachtet)

| Option | Pro | Contra |
|---|---|---|
| **Modularer Monolith (gewählt)** | geringer Ops-Aufwand, gemeinsame Tx, einfachere DevExperience; Module lassen sich später zu Services extrahieren | Disziplin nötig, damit Module nicht in einander verwachsen |
| Microservices ab Tag 1 | echte Isolation, unabhängige Skalierung | massiver Overhead (CI/CD, Obs., Netzwerk) für ein Lernprojekt; vorzeitige Verteilung |
| Klassischer Monolith (keine Modulgrenzen) | am schnellsten | schwer wartbar, keine Lern-Erfahrung für Modularität |

## Konsequenzen

- **Positiv:** Architektur-Disziplin (DDD, schema-per-module) wird eingeübt;
  späterer Split an den Event-Seams möglich.
- **Negativ / Risiken:** Module können bei Nachlässigkeit koppeln → später durch
  **ArchUnit** (M13) automatisch erzwungen.
- **Folgen:** `common` stellt den Shared Kernel (Event-Bus-Port, Outbox);
  Module kommunizieren über Events (ADR-0003).

## Referenzen

- Roadmap: `docs/architecture/overview.md`
- Verwandt: ADR-0003 (Event-Bus-Port)
