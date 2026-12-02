# Vacation Planner

Ein Lernprojekt für Software-Architektur: eine Plattform zur **Urlaubsplanung**
(Trips, Budget, **automatischer Sparplan**, **Kosten-Teilung**, Unterkunft &
Aktivitäten, **An- und Abreise**, Packlisten, Wetter/POIs).

Trips lassen sich per Einladung **teilen** (rollenbasiert) — bewusst **ohne
Echtzeit-Co-Editing** im MVP.

## Stack (Auszug)

| Schicht | Technologie |
|---|---|
| Backend | Java 25 · **Spring Boot 4** (Spring Framework 7 / Hibernate 7 / Jakarta EE 11) |
| Frontend | **Vue 3.5 PWA** (Mobile-First) · Vite 7 · TypeScript · Tailwind v4 |
| Messaging | **Outbox-Pattern** (Zustellung prozessintern, ADR-0014) |
| Auth | **Keycloak** (OIDC, PKCE) |
| DB | **PostgreSQL 18** (schema-per-module) |
| Infra | Docker Compose · Portainer-Stack auf dem NAS · Images in ghcr.io |

> Vollständige Architektur und Begründung: [`docs/architecture/overview.md`](docs/architecture/overview.md)
> und die [ADRs](docs/adr/README.md).

## Architektur-Prinzipien

- **Modularer Monolith** (Bounded Contexts = Maven-Module, je eigenes DB-Schema) als
  Vorbereitung auf einen späteren Microservice-Split.
- **Event-Driven Seams**: Module kommunizieren über Domain-Events (Outbox-Pattern),
  nicht über direkte Code-Aufrufe.
- **Dokumentation zuerst**: Jede Architektur-Entscheidung wird als ADR festgehalten,
  jeder PR erklärt **warum** etwas gemacht wurde.

## Schnellstart (lokales Dev-Stack)

Voraussetzungen: Docker (mit WSL2-/Docker-Desktop-Integration), JDK 25, Node 22.

```bash
# 1. Infra (Postgres, Keycloak, Mailpit) starten
cp infra/docker/.env.example infra/docker/.env
docker compose --env-file infra/docker/.env -f infra/docker/docker-compose.yml up -d

# 2. Doku-Site lokal ansehen
npm install
npm run docs:serve
```

Detaillierte Einrichtung: [`docs/runbooks/local-setup.md`](docs/runbooks/local-setup.md).

## Repository-Struktur

```
apps/      backend (Maven-Multi-Module) · frontend (Vue PWA)
infra/     docker (Compose, NAS-Stack, Keycloak) · runner-nas (CI-Runner)
docs/      architecture · adr · modules · runbooks (mkdocs-Site)
.github/   CI/CD · PR-Template · CODEOWNERS
```

## Entwicklung & Konventionen

- **Conventional Commits** (`feat:`, `fix:`, `docs:` …) — erzwungen via commitlint.
- **Jeder PR** nutzt das [PR-Template](.github/pull_request_template.md) und enthält
  zwingend eine **„Warum"-Sektion**.
- Architektur-Regeln werden mit **ArchUnit** automatisiert geprüft.

## Status

Alle Meilensteine M0–M13 sind abgeschlossen (M8–M11 bewusst verworfen); die App läuft produktiv als
Portainer-Stack auf dem NAS. Weiterentwicklung läuft über GitHub-Issues. Siehe die Roadmap in
[`docs/architecture/overview.md`](docs/architecture/overview.md#roadmap) und die Änderungen unter
[`docs/changelog/`](docs/changelog/).
