# Architektur-Übersicht & Roadmap

## Kontext

Plattform zur Urlaubsplanung: Nutzer legen einen Trip an, laden Mitreisende ein
(rollenbasiertes Teilen, **ohne Echtzeit-Co-Editing**), planen Budget/Unterkunft/
Aktivitäten, teilen Kosten, arbeiten über einen **automatischen Sparplan** auf
Anzahlung/Restzahlung hin und lassen sich erinnern.

## Stil: Modularer Monolith

Ein Spring-Boot-Service mit klar getrennten Modulen (Bounded Contexts). Jedes Modul:

- eigene Schichten `domain / application / infrastructure / interfaces`,
- **eigenes DB-Schema** (schema-per-module) zur späteren Abspaltung,
- keine Quer-Abhängigkeiten außer über Domain-Events / abstrakte Ports.

> Warum kein direkter Microservice-Stack? Siehe [ADR-0002](../adr/0002-modular-monolith.md). Kurz: weniger
> Betriebsaufwand, aber gleiche Modularität — der Split bleibt jederzeit möglich,
> weil Module schon jetzt über Events entkoppelt sind.

## Komponenten-Übersicht

```
Browser (Vue 3 PWA) --REST--> [ Spring Boot 4 Monolith ] --Outbox--> EventHandler
                                       |                                   |
                                  PostgreSQL                     (Aufräumen bei Trip-Delete,
                                     |                          Notifications-Fanout,
                              schema-per-module                   Wetter/POI-Adapter)
```

| Schicht | Wahl |
|---|---|
| Backend | Java 25 · Spring Boot 4 (Spring 7 / Hibernate 7 / Jakarta EE 11) |
| Frontend | Vue 3.5 PWA (Mobile-First) · Vite 7 · TypeScript · Tailwind v4 |
| Messaging | Outbox-Pattern, Zustellung prozessintern (ADR-0014) |
| Auth | Keycloak 26 (OIDC, PKCE) |
| DB | PostgreSQL 18 |
| Infra | Docker Compose · Portainer-Stack auf dem NAS |

## Roadmap (Meilensteine)

Jeder Meilenstein ist für sich abgeschlossen & deploybar und schließt mit Doku/Changelog ab.

| # | Meilenstein | Status |
|---|---|---|
| M0 | Fundament & Doku-Policy (Repo, compose, PR-Template, commitlint, mkdocs) | ✅ |
| M1 | Backend-Skeleton (Maven-Multi-Module, `common`, trips-CRUD, Flyway) | ✅ |
| M2 | Auth (Keycloak Realm/Client, Spring Security OAuth2 Resource Server) | ✅ |
| M3 | Eventing (Outbox, notifications-Consumer; zuerst NATS/JetStream, seit ADR-0014 prozessintern) | ✅ |
| M4 | Sparplan (`savings`) & Collaboration (Teilen/Einladungen/ACLs, o. Echtzeit) | ✅ |
| M5 | Weitere Features (`expenses`, `packing`, `integrations` Wetter/POI) | ✅ |
| M6 | Frontend (Mobile-First PWA, Trips/Savings) | ✅ |
| M7 | Containerisierung (Multi-Stage Dockerfiles, Backend-Image validiert) | ✅ |
| M8–M11 | K8s, GitOps, Observability-Stack, Sealed Secrets | ⛔ verworfen – Betrieb per Portainer auf dem NAS, Artefakte entfernt |
| M12 | CI/CD (GitHub Actions, PR-Checks) | ✅ |
| M13 | Härtegrad (ArchUnit, Resilience4j, Trivy, Doku-Final) | ✅ |

## Architektur-Entscheidungen

Alle Entscheidungen stehen als ADRs unter [`docs/adr/`](../adr/README.md), z. B.
[0002 Modularer Monolith](../adr/0002-modular-monolith.md),
[0013 Offline-first](../adr/0013-offline-first-sync.md),
[0014 Events prozessintern](../adr/0014-events-prozessintern-zustellen.md).
