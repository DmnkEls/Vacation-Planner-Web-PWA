# Runbook: Lokales Setup

## Voraussetzungen

| Tool | Version | Zweck |
|---|---|---|
| Docker (+ WSL2-/Docker-Desktop-Integration) | aktuell | Infra-Dienste, später Images |
| JDK | 25 | Backend (ab M1) |
| Maven | 3.9+ | Backend-Build (ab M1) |
| Node.js | 22 | Frontend + Root-Tooling |
| kubectl / kind / helm | aktuell | ab M7/M8 |

## 1. Repo klonen & Tooling installieren

```bash
git clone <repo-url> vacation-planner
cd vacation-planner
npm install        # installiert commitlint + lefthook und richtet Git-Hooks ein
```

Danach sind Git-Hooks aktiv: **Conventional Commits** werden beim Committen geprüft
(commit-msg), vor dem Commit laufen Sicherheits-Checks (pre-commit).

## 2. Infra-Dienste starten (Postgres, Keycloak, NATS, Mailpit)

```bash
cp infra/docker/.env.example infra/docker/.env     # ggf. Passwörter anpassen
npm run infra:up            # = docker compose … up -d
```

Erreichbar unter:

| Dienst | Adresse |
|---|---|
| PostgreSQL | `localhost:5432` (DB `vacation`, User/Pwd `vacation`) |
| Keycloak Admin | http://localhost:8080 (admin/admin) |
| NATS Client | `nats://localhost:4222` |
| NATS Monitor | http://localhost:8222 |
| Mailpit Web-UI | http://localhost:8025 |

Status prüfen:

```bash
docker compose -f infra/docker/docker-compose.yml ps
```

Stoppen: `npm run infra:down`.

## 3. Doku lokal ansehen

```bash
npm run docs:serve       # http://localhost:8000  (mkdocs-material via Docker)
```

## Häufige Probleme

- **`docker: command not found` (WSL):** Docker-Desktop → Settings → Resources →
  WSL-Integration für die Distro aktivieren.
- **Port schon belegt:** in `infra/docker/.env` den jeweiligen Port (`*_PORT`) ändern.
- **Keycloak-Realm fehlt:** wird ab M2 per `scripts/seed-keycloak.sh` angelegt.
