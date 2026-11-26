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

> Warum kein direkter Microservice-Stack? Siehe ADR-0002 (folgt). Kurz: weniger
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
| Infra | Docker · kind · Helm · ArgoCD · Terraform |
| Observability | Prometheus · Loki · Tempo (OTel) · Grafana |

## Roadmap (Meilensteine)

Jeder Meilenstein ist für sich abgeschlossen & deploybar und schließt mit Doku/Changelog ab.

| # | Meilenstein | Status |
|---|---|---|
| M0 | Fundament & Doku-Policy (Repo, compose, PR-Template, commitlint, mkdocs) | ✅ |
| M1 | Backend-Skeleton (Maven-Multi-Module, `common`, trips-CRUD, Flyway) | ✅ |
| M2 | Auth (Keycloak Realm/Client, Spring Security OAuth2 Resource Server) | ✅ |
| M3 | Eventing (NATS/JetStream + Outbox, notifications-Consumer) | ✅ |
| M4 | Sparplan (`savings`) & Collaboration (Teilen/Einladungen/ACLs, o. Echtzeit) | ✅ |
| M5 | Weitere Features (`expenses`, `packing`, `integrations` Wetter/POI) | ✅ |
| M6 | Frontend (Mobile-First PWA, Trips/Savings) | ✅ |
| M7 | Containerisierung (Multi-Stage Dockerfiles, Backend-Image validiert) | ✅ |
| M8 | K8s lokal (kind via Terraform, Helm-Charts) | 🟦 Artefakte vorhanden, nicht in CI/Cluster validiert |
| M9 | GitOps (ArgoCD, Env-Trennung) | 🟦 Artefakte vorhanden, nicht validiert |
| M10 | Observability (Prometheus/Loki/Tempo/Grafana) | 🟦 Values vorhanden, nicht validiert |
| M11 | Secrets (Sealed Secrets) | 🟦 Workflow dokumentiert, nicht validiert |
| M12 | CI/CD (GitHub Actions, PR-Checks) | ✅ |
| M13 | Härtegrad (ArchUnit, Resilience4j, k6, Trivy, Doku-Final) | ✅ |

## Offene Architektur-Entscheidungen (ADRs anlegen)

- 0002 Modularer Monolith statt Microservices
- 0003 NATS/JetStream als Event-Bus (statt Spring-`ApplicationEvent`)
- 0004 Collaboration: Teilen ohne Echtzeit
- 0005 Spring Boot 4 / Java 25
